use scraper::{Html, Selector};

use crate::http::BASE;

#[derive(Clone, Debug, uniffi::Record)]
pub struct Card {
    pub id: String,
    pub title: String,
    pub path: String,
    pub poster: String,
    pub info: String,
    pub kind: String,
}

pub fn normalize_path(path: &str) -> String {
    let path = path.trim();
    if path.starts_with("http://") || path.starts_with("https://") {
        path.to_string()
    } else if path.starts_with('/') {
        format!("{BASE}{path}")
    } else {
        format!("{BASE}/{path}")
    }
}

pub fn parse_cards(html: &str) -> Vec<Card> {
    parse_cards_filtered(html, None)
}

pub fn parse_homepage_cards(html: &str) -> Vec<Card> {
    parse_cards_filtered(html, None)
}

pub fn is_korean_series_info(info: &str) -> bool {
    let info = info.to_lowercase();
    [
        "корея",
        "корей",
        "south korea",
        "southkorea",
        "republic of korea",
        "korea",
        "한국",
    ]
    .iter()
    .any(|country| info.contains(country))
}

pub fn is_dorama(card: &Card) -> bool {
    card.path.contains("/series/") && is_korean_series_info(&card.info)
}

fn parse_cards_filtered(html: &str, kind_filter: Option<&str>) -> Vec<Card> {
    let doc = Html::parse_document(html);
    let item_sel = Selector::parse("div.b-content__inline_item").unwrap();
    let img_sel = Selector::parse("img").unwrap();
    let link_sel = Selector::parse("div.b-content__inline_item-link a").unwrap();
    let misc_sel = Selector::parse("div.misc").unwrap();
    let cat_sel = Selector::parse("span.cat").unwrap();

    let mut cards = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for item in doc.select(&item_sel) {
        let path = item.value().attr("data-url").unwrap_or_default();
        if path.is_empty() {
            continue;
        }

        let mut kind = "films".to_string();
        let path_lower = path.to_ascii_lowercase();
        if let Some(cat) = item.select(&cat_sel).next() {
            let classes: Vec<&str> = cat.value().classes().collect();
            if classes.contains(&"dorama") || classes.contains(&"doramas") {
                kind = "doramas".to_string();
            } else if classes.contains(&"series") {
                kind = "series".to_string();
            } else if classes.contains(&"cartoons") {
                kind = "cartoons".to_string();
            } else if classes.contains(&"anime") || classes.contains(&"animation") {
                kind = "anime".to_string();
            } else if classes.contains(&"dorama") || classes.contains(&"dramy") {
                kind = "doramas".to_string();
            }
        }
        if path_lower.contains("/series/") {
            if kind != "doramas" {
                kind = "series".to_string();
            }
        } else if path_lower.contains("/cartoons/") {
            kind = "cartoons".to_string();
        } else if path_lower.contains("/animation/") {
            kind = "anime".to_string();
        } else if path_lower.contains("/dramy/") {
            kind = "doramas".to_string();
        }

        if kind_filter.is_some_and(|filter| kind != filter) {
            continue;
        }

        let path = normalize_path(path);
        if !seen.insert(path.clone()) {
            continue;
        }

        let id = item.value().attr("data-id").unwrap_or_default().to_string();
        let poster = item
            .select(&img_sel)
            .find_map(|image| {
                ["data-src", "data-original", "data-lazy-src", "src"]
                    .iter()
                    .filter_map(|attribute| image.value().attr(attribute))
                    .find(|value| {
                        !value.trim().is_empty()
                            && !value.starts_with("data:image/")
                            && !value.ends_with("blank.gif")
                    })
            })
            .unwrap_or_default()
            .to_string();
        let title = item
            .select(&link_sel)
            .next()
            .map(|a| a.text().collect::<String>().trim().to_string())
            .unwrap_or_default();
        let info = item
            .select(&misc_sel)
            .next()
            .map(|d| d.text().collect::<String>().trim().to_string())
            .filter(|text| !text.is_empty())
            .unwrap_or_else(|| {
                let text = item
                    .text()
                    .collect::<Vec<_>>()
                    .join(" ")
                    .split_whitespace()
                    .collect::<Vec<_>>()
                    .join(" ");
                text.strip_prefix(&title)
                    .unwrap_or_default()
                    .trim()
                    .to_string()
            });

        cards.push(Card {
            id,
            title,
            path,
            poster,
            info,
            kind,
        });
    }
    cards
}

#[cfg(test)]
mod tests {
    use super::{is_dorama, is_korean_series_info, parse_cards, parse_homepage_cards};

    #[test]
    fn homepage_cards_include_films_and_series_in_source_order() {
        let html = r#"
            <div class="b-content__inline_item" data-id="1" data-url="/films/one/">
                <span class="cat films"></span>
                <div class="b-content__inline_item-link"><a>Фильм</a></div>
            </div>
            <div class="b-content__inline_item" data-id="2" data-url="/series/one/">
                <span class="cat series"></span>
                <div class="b-content__inline_item-link"><a>Сериал 1</a></div>
            </div>
            <div class="b-content__inline_item" data-id="3" data-url="/animation/anime/">
                <span class="cat animation"></span>
                <div class="b-content__inline_item-link"><a>Аниме</a></div>
            </div>
            <div class="b-content__inline_item" data-id="4" data-url="/dramy/dorama/">
                <span class="cat dramy"></span>
                <div class="b-content__inline_item-link"><a>Дорама</a></div>
            </div>
        "#;

        let cards = parse_homepage_cards(html);

        assert_eq!(cards.len(), 4);
        assert_eq!(cards[0].title, "Фильм");
        assert_eq!(cards[0].kind, "films");
        assert_eq!(cards[1].title, "Сериал 1");
        assert_eq!(cards[1].kind, "series");
        assert_eq!(cards[2].kind, "anime");
        assert_eq!(cards[3].kind, "doramas");
    }

    #[test]
    fn card_parser_prefers_lazy_poster_url_over_placeholder() {
        let html = r#"
            <div class="b-content__inline_item" data-id="5" data-url="/films/poster/">
                <img src="/templates/hdrezka/images/blank.gif"
                     data-src="https://statichdrezka.ac/i/poster.jpg">
                <div class="b-content__inline_item-link"><a>Постер</a></div>
            </div>
        "#;
        let cards = parse_cards(html);
        assert_eq!(
            cards.first().map(|card| card.poster.as_str()),
            Some("https://statichdrezka.ac/i/poster.jpg")
        );
    }

    #[test]
    fn doramas_are_korean_series_not_drama_genre_or_films() {
        let html = r#"
            <div class="b-content__inline_item" data-id="1" data-url="/series/korean/">
                <span class="cat series"></span>
                <div class="b-content__inline_item-link"><a>Корейский сериал</a></div>
                <div class="misc">2025, Южная Корея</div>
            </div>
            <div class="b-content__inline_item" data-id="2" data-url="/series/us-drama/">
                <span class="cat series"></span>
                <div class="b-content__inline_item-link"><a>Американская драма</a></div>
                <div class="misc">2025, США, Драма</div>
            </div>
            <div class="b-content__inline_item" data-id="3" data-url="/series/korea-without-misc/">
                <span class="cat series"></span>
                <div class="b-content__inline_item-link">
                    <a>Сериал</a><span>2025, Южная Корея</span>
                </div>
            </div>
            <div class="b-content__inline_item" data-id="4" data-url="/films/korean/">
                <span class="cat films"></span>
                <div class="b-content__inline_item-link"><a>Корейский фильм</a></div>
                <div class="misc">2025, Корея</div>
            </div>
        "#;
        let cards = parse_cards(html);

        assert!(is_dorama(&cards[0]));
        assert!(!is_dorama(&cards[1]));
        assert!(is_dorama(&cards[2]));
        assert!(!is_dorama(&cards[3]));
    }

    #[test]
    fn korean_country_marker_is_found_in_detail_metadata() {
        assert!(is_korean_series_info(
            "2025 • Южная Корея • Драма • 60 мин."
        ));
        assert!(is_korean_series_info("South Korea"));
        assert!(!is_korean_series_info("США • Драма"));
    }
}
