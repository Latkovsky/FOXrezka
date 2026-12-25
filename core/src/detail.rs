use regex::Regex;
use scraper::{Html, Selector};
use std::sync::OnceLock;

use crate::catalog::normalize_path;
use crate::CoreError;

#[derive(Clone, Debug, uniffi::Record)]
pub struct Translator {
    pub id: String,
    pub name: String,
    pub premium: bool,
    pub active: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct Episode {
    pub season_id: String,
    pub episode_id: String,
    pub title: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct Season {
    pub id: String,
    pub title: String,
    pub episodes: Vec<Episode>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MovieDetail {
    pub id: String,
    pub path: String,
    pub title: String,
    pub original_title: String,
    pub description: String,
    pub poster: String,
    pub info: String,
    pub release_date: String,
    pub genres: String,
    pub runtime: String,
    pub media_type: String,
    pub episode_count: u32,
    pub rating: String,
    pub is_series: bool,
    pub translators: Vec<Translator>,
    pub seasons: Vec<Season>,
    pub default_translator: String,
    pub default_season: String,
    pub default_episode: String,
    pub favs: String,
    pub streams_raw: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct Quality {
    pub label: String,
    pub url: String,
    pub is_hls: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct StreamSet {
    pub qualities: Vec<Quality>,
}

pub fn parse_detail(html: &str, path: &str) -> Result<MovieDetail, CoreError> {
    let doc = Html::parse_document(html);

    let title = text_of(&doc, "div.b-post__title h1");
    if title.is_empty() {
        return Err(CoreError::Parse {
            msg: "не удалось разобрать страницу фильма".to_string(),
        });
    }
    let original_title = text_of(&doc, "div.b-post__origtitle");
    let description = text_of(&doc, "div.b-post__description_text");
    let poster = doc
        .select(&Selector::parse("div.b-sidecover img").unwrap())
        .next()
        .and_then(|image| {
            ["data-src", "data-original", "data-lazy-src", "src"]
                .iter()
                .filter_map(|attribute| image.value().attr(attribute))
                .find(|url| {
                    !url.trim().is_empty()
                        && !url.starts_with("data:image/")
                        && !url.ends_with("blank.gif")
                })
        })
        .map(normalize_path)
        .unwrap_or_default();

    let rows = info_rows(&doc);
    let mut info_parts: Vec<String> = Vec::new();
    for key in ["Дата выхода", "Страна", "Жанр", "Время"] {
        if let Some(v) = rows.get(key) {
            let v = v.trim();
            if !v.is_empty() {
                info_parts.push(v.to_string());
            }
        }
    }
    let info = info_parts.join(" • ");
    let release_date = rows.get("Дата выхода").cloned().unwrap_or_default();
    let genres = rows.get("Жанр").cloned().unwrap_or_default();
    let runtime = rows.get("Время").cloned().unwrap_or_default();

    let rating = rows
        .get("Рейтинги")
        .and_then(|v| {
            Regex::new(r"\d+[.,]\d+")
                .ok()
                .and_then(|re| re.find(v).map(|m| m.as_str().replace(',', ".")))
        })
        .unwrap_or_default();

    let mut translators = Vec::new();
    let premium_marker = Selector::parse(".b-prem_translator, .b-prem-icon, .premium-icon").ok();
    if let Ok(sel) = Selector::parse("li.b-translator__item") {
        for item in doc.select(&sel) {
            let id = item
                .value()
                .attr("data-translator_id")
                .unwrap_or_default()
                .to_string();
            if id.is_empty() {
                continue;
            }
            let name = item.text().collect::<String>().trim().to_string();
            let classes: Vec<&str> = item.value().classes().collect();
            let premium = classes.contains(&"b-prem_translator")
                || premium_marker
                    .as_ref()
                    .is_some_and(|marker| item.select(marker).next().is_some())
                || item
                    .value()
                    .attr("data-premium")
                    .is_some_and(|value| value == "1" || value == "true");
            translators.push(Translator {
                id,
                name,
                premium,
                active: classes.contains(&"active"),
            });
        }
    }

    let mut seasons = Vec::new();
    let season_titles = season_titles(&doc);
    if let Ok(sel) = Selector::parse("ul[id^=\"simple-episodes-list-\"]") {
        for ul in doc.select(&sel) {
            let season_id = ul
                .value()
                .id()
                .unwrap_or_default()
                .trim_start_matches("simple-episodes-list-")
                .to_string();
            if season_id.is_empty() {
                continue;
            }
            let mut episodes = Vec::new();
            if let Ok(ep_sel) = Selector::parse("li.b-simple_episode__item") {
                for li in ul.select(&ep_sel) {
                    let ep_id = li
                        .value()
                        .attr("data-episode_id")
                        .unwrap_or_default()
                        .to_string();
                    let s_id = li
                        .value()
                        .attr("data-season_id")
                        .unwrap_or_default()
                        .to_string();
                    if ep_id.is_empty() {
                        continue;
                    }
                    episodes.push(Episode {
                        season_id: s_id,
                        episode_id: ep_id,
                        title: li.text().collect::<String>().trim().to_string(),
                    });
                }
            }
            seasons.push(Season {
                id: season_id.clone(),
                title: season_titles
                    .get(&season_id)
                    .cloned()
                    .unwrap_or_else(|| format!("Сезон {season_id}")),
                episodes,
            });
        }
    }
    seasons.sort_by_key(|s| s.id.parse::<u32>().unwrap_or(0));

    let id = Regex::new(r"initCDN(?:Movies|Series)Events\(\s*(\d+)")
        .ok()
        .and_then(|re| re.captures(html).map(|c| c[1].to_string()))
        .unwrap_or_default();

    let series_re = Regex::new(r"initCDNSeriesEvents\(\s*\d+,\s*(\d+),\s*(\d+),\s*(\d+)").unwrap();
    let movie_re = Regex::new(r"initCDNMoviesEvents\(\s*\d+,\s*(\d+)").unwrap();
    let (default_translator, default_season, default_episode) =
        if let Some(c) = series_re.captures(html) {
            (c[1].to_string(), c[2].to_string(), c[3].to_string())
        } else if let Some(c) = movie_re.captures(html) {
            (c[1].to_string(), String::new(), String::new())
        } else {
            (String::new(), String::new(), String::new())
        };

    let favs = doc
        .select(&Selector::parse("input#ctrl_favs").unwrap())
        .next()
        .and_then(|e| e.value().attr("value"))
        .unwrap_or_default()
        .to_string();

    let streams_raw = extract_streams_raw(html).unwrap_or_default();
    let is_series = !seasons.is_empty() || path.contains("/series/");
    let episode_count = seasons
        .iter()
        .map(|season| season.episodes.len() as u32)
        .sum();

    Ok(MovieDetail {
        id,
        path: normalize_path(path),
        title,
        original_title,
        description,
        poster,
        info,
        release_date,
        genres,
        runtime,
        media_type: if is_series {
            "Сериал"
        } else {
            "Фильм"
        }
        .to_string(),
        episode_count,
        rating,
        is_series,
        translators,
        seasons,
        default_translator,
        default_season,
        default_episode,
        favs,
        streams_raw,
    })
}

pub fn parse_streams(raw: &str) -> Vec<Quality> {
    let raw = raw.replace("\\/", "/");
    static TAG_RE: OnceLock<Regex> = OnceLock::new();
    let tag_re = TAG_RE.get_or_init(|| Regex::new(r"<[^>]*>").expect("constant regex"));
    let mut result: Vec<Quality> = Vec::new();

    for chunk in raw.split(",[") {
        let chunk = chunk.trim().trim_start_matches('[');
        let Some((label, rest)) = chunk.split_once(']') else {
            continue;
        };
        // premium-only quality entries are wrapped in a special span; skip them
        if label.contains("pjs-prem-quality") {
            continue;
        }
        let label = tag_re.replace_all(label, "").to_string();
        let label = label.trim();
        if label.is_empty() {
            continue;
        }
        let urls: Vec<&str> = rest
            .split(" or ")
            .map(|u| u.trim())
            .filter(|u| u.starts_with("https://"))
            .collect();
        if urls.is_empty() {
            continue;
        }
        let chosen = urls
            .iter()
            .find(|u| u.contains("manifest.m3u8"))
            .copied()
            .unwrap_or(urls[0]);
        result.push(Quality {
            label: label.to_string(),
            url: chosen.replace("\\/", "/"),
            is_hls: chosen.contains("manifest.m3u8"),
        });
    }

    result.sort_by_key(|q| {
        let digits: String = q.label.chars().take_while(|c| c.is_ascii_digit()).collect();
        std::cmp::Reverse(digits.parse::<u32>().unwrap_or(0))
    });
    result
}

fn extract_streams_raw(html: &str) -> Option<String> {
    let anchor = html.find("\"id\":\"cdnplayer\"")?;
    let key = "\"streams\":\"";
    let rel = html[anchor..].find(key)?;
    let start = anchor + rel + key.len() - 1; // position of opening quote of the value
    let bytes = html.as_bytes();
    let mut i = start + 1;
    let mut escaped = false;
    while i < bytes.len() {
        let b = bytes[i];
        if escaped {
            escaped = false;
        } else if b == b'\\' {
            escaped = true;
        } else if b == b'"' {
            break;
        }
        i += 1;
    }
    if i >= bytes.len() {
        return None;
    }
    serde_json::from_str::<String>(&html[start..=i]).ok()
}

pub(crate) fn parse_series_response(body: &str) -> Result<String, CoreError> {
    let value: serde_json::Value = serde_json::from_str(body).map_err(|e| CoreError::Parse {
        msg: format!("ответ сервера не JSON: {e}"),
    })?;
    if !value
        .get("success")
        .and_then(|v| v.as_bool())
        .unwrap_or(false)
    {
        let msg = value
            .get("message")
            .and_then(|v| v.as_str())
            .unwrap_or("сервер не отдал ссылки")
            .to_string();
        return Err(CoreError::Parse { msg });
    }
    if value
        .get("premium_content")
        .and_then(|v| v.as_i64())
        .unwrap_or(0)
        == 1
    {
        return Err(CoreError::Auth {
            msg: "эта озвучка доступна только с Premium".to_string(),
        });
    }
    Ok(value
        .get("url")
        .and_then(|v| v.as_str())
        .unwrap_or_default()
        .to_string())
}

fn text_of(doc: &Html, css: &str) -> String {
    Selector::parse(css)
        .ok()
        .and_then(|sel| doc.select(&sel).next())
        .map(|e| e.text().collect::<String>().trim().to_string())
        .unwrap_or_default()
}

fn info_rows(doc: &Html) -> std::collections::BTreeMap<String, String> {
    let mut map = std::collections::BTreeMap::new();
    let Ok(row_sel) = Selector::parse("div.b-post__infotable_right tr") else {
        return map;
    };
    let Ok(label_sel) = Selector::parse("td.l h2") else {
        return map;
    };
    let Ok(cell_sel) = Selector::parse("td") else {
        return map;
    };
    for row in doc.select(&row_sel) {
        let Some(label_el) = row.select(&label_sel).next() else {
            continue;
        };
        let label = label_el
            .text()
            .collect::<String>()
            .trim()
            .trim_end_matches(':')
            .to_string();
        let cells: Vec<_> = row.select(&cell_sel).collect();
        if cells.len() < 2 {
            continue;
        }
        let value = cells[1]
            .text()
            .collect::<String>()
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ");
        map.insert(label, value);
    }
    map
}

fn season_titles(doc: &Html) -> std::collections::BTreeMap<String, String> {
    let mut map = std::collections::BTreeMap::new();
    let Ok(sel) = Selector::parse("ul#simple-seasons-tabs li") else {
        return map;
    };
    for li in doc.select(&sel) {
        if let Some(id) = li.value().attr("data-tab_id") {
            map.insert(
                id.to_string(),
                li.text().collect::<String>().trim().to_string(),
            );
        }
    }
    map
}

#[cfg(test)]
mod tests {
    use super::{extract_streams_raw, parse_detail, parse_series_response, parse_streams};
    use crate::CoreError;

    #[test]
    fn extracts_json_escaped_stream_data_without_truncating_quotes() {
        let html = r#"{"id":"cdnplayer","streams":"[1080p]https:\/\/cdn.example\/manifest.m3u8?token=\"x\""}"#;
        let raw = extract_streams_raw(html).expect("streams field");
        assert_eq!(raw, r#"[1080p]https://cdn.example/manifest.m3u8?token="x""#);
    }

    #[test]
    fn parses_stream_qualities_and_rejects_insecure_or_premium_urls() {
        let qualities = parse_streams(
            r#"[720p]https://cdn.example/720.mp4 or https://cdn.example/manifest.m3u8,[1080p]https://cdn.example/manifest.m3u8,[<span class="pjs-prem-quality">2160p</span>]https://cdn.example/4k.m3u8,[480p]http://cdn.example/480.mp4"#,
        );
        assert_eq!(qualities.len(), 2);
        assert_eq!(qualities[0].label, "1080p");
        assert!(qualities[0].is_hls);
        assert_eq!(qualities[1].url, "https://cdn.example/manifest.m3u8");
    }

    #[test]
    fn parses_series_ajax_success_and_reports_server_errors() {
        assert_eq!(
            parse_series_response(r#"{"success":true,"url":"[720p]https://cdn.example/a.m3u8"}"#)
                .expect("successful response"),
            "[720p]https://cdn.example/a.m3u8"
        );
        assert!(matches!(
            parse_series_response(r#"{"success":false,"message":"Недоступно"}"#),
            Err(CoreError::Parse { msg }) if msg == "Недоступно"
        ));
        assert!(matches!(
            parse_series_response(r#"{"success":true,"premium_content":1}"#),
            Err(CoreError::Auth { .. })
        ));
        assert!(parse_series_response("not json").is_err());
    }

    #[test]
    fn parses_detail_models_and_episode_defaults() {
        let html = r#"
            <div class="b-post__title"><h1>Тестовый сериал</h1></div>
            <div class="b-post__origtitle">Test Series</div>
            <div class="b-post__description_text">Описание сериала</div>
            <div class="b-post__infotable_right"><table>
                <tr><td class="l"><h2>Дата выхода:</h2></td><td>2025</td></tr>
                <tr><td class="l"><h2>Жанр:</h2></td><td>Драма</td></tr>
                <tr><td class="l"><h2>Время:</h2></td><td>45 мин.</td></tr>
                <tr><td class="l"><h2>Рейтинги:</h2></td><td>8,7</td></tr>
            </table></div>
            <ul id="simple-seasons-tabs"><li data-tab_id="1">Первый сезон</li></ul>
            <ul id="simple-episodes-list-1">
                <li class="b-simple_episode__item" data-season_id="1" data-episode_id="11">Серия 1</li>
                <li class="b-simple_episode__item" data-season_id="1" data-episode_id="12">Серия 2</li>
            </ul>
            <li class="b-translator__item active" data-translator_id="5">Озвучка</li>
            <li class="b-translator__item b-prem_translator" data-translator_id="6">Премиум-озвучка</li>
            <script>initCDNSeriesEvents(77, 5, 1, 11)</script>
        "#;
        let detail = parse_detail(html, "/series/test/").expect("detail model");

        assert_eq!(detail.title, "Тестовый сериал");
        assert_eq!(detail.original_title, "Test Series");
        assert_eq!(detail.release_date, "2025");
        assert_eq!(detail.genres, "Драма");
        assert_eq!(detail.runtime, "45 мин.");
        assert_eq!(detail.rating, "8.7");
        assert!(detail.is_series);
        assert_eq!(detail.episode_count, 2);
        assert_eq!(detail.default_translator, "5");
        assert_eq!(detail.default_season, "1");
        assert_eq!(detail.default_episode, "11");
        assert_eq!(detail.seasons[0].title, "Первый сезон");
        assert_eq!(detail.seasons[0].episodes.len(), 2);
        assert_eq!(detail.translators.len(), 2);
        assert!(!detail.translators[0].premium);
        assert!(detail.translators[1].premium);
    }
}
