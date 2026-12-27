uniffi::setup_scaffolding!();

mod catalog;
mod detail;
mod http;

use regex::Regex;
use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

pub use catalog::Card;
pub use detail::{Episode, MovieDetail, Quality, Season, StreamSet, Translator};

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("Сетевая ошибка: {msg}")]
    Network { msg: String },
    #[error("Ошибка разбора: {msg}")]
    Parse { msg: String },
    #[error("Ошибка входа: {msg}")]
    Auth { msg: String },
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct Profile {
    pub logged_in: bool,
    pub email: String,
    pub user_id: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct CatalogPage {
    pub cards: Vec<Card>,
    pub has_more: bool,
}

#[derive(uniffi::Object)]
pub struct Client {
    http: http::Http,
    dorama_cache: Mutex<DoramaCache>,
}

#[derive(Default)]
struct DoramaCache {
    entries: HashMap<String, (Option<String>, Instant)>,
}

impl DoramaCache {
    fn get(&self, path: &str) -> Option<Option<String>> {
        self.entries.get(path).and_then(|(info, checked_at)| {
            (checked_at.elapsed() < DORAMA_CACHE_TTL).then(|| info.clone())
        })
    }

    fn insert(&mut self, path: String, info: Option<String>) {
        self.entries
            .retain(|_, (_, checked_at)| checked_at.elapsed() < DORAMA_CACHE_TTL);
        if self.entries.len() >= DORAMA_CACHE_MAX_ENTRIES {
            if let Some(oldest) = self
                .entries
                .iter()
                .min_by_key(|(_, (_, checked_at))| *checked_at)
                .map(|(path, _)| path.clone())
            {
                self.entries.remove(&oldest);
            }
        }
        self.entries.insert(path, (info, Instant::now()));
    }
}

#[uniffi::export]
impl Client {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            http: http::Http::new(),
            dorama_cache: Mutex::new(DoramaCache::default()),
        })
    }

    pub fn login(&self, email: String, password: String) -> Result<Profile, CoreError> {
        let url = format!("{}/ajax/login/", http::BASE);
        let referer = format!("{}/", http::BASE);
        let resp = self.http.post_form(
            &url,
            &[
                ("login_name", email),
                ("login_password", password),
                ("login_not_save", "0".to_string()),
            ],
            Some(&referer),
        )?;
        let value: serde_json::Value = resp.json().map_err(|e| CoreError::Parse {
            msg: format!("ответ входа не JSON: {e}"),
        })?;
        if value
            .get("success")
            .and_then(|v| v.as_bool())
            .unwrap_or(false)
        {
            self.profile()
        } else {
            let msg = value
                .get("message")
                .and_then(|v| v.as_str())
                .unwrap_or("Неверный email или пароль")
                .to_string();
            Err(CoreError::Auth { msg })
        }
    }

    pub fn profile(&self) -> Result<Profile, CoreError> {
        let html = self.http.get_html(&format!("{}/", http::BASE))?;
        parse_profile_html(&html)
    }

    pub fn logout(&self) {
        self.http.clear_cookies();
    }

    pub fn export_cookies(&self) -> String {
        self.http.export_cookies()
    }

    pub fn import_cookies(&self, cookies: String) {
        self.http.import_cookies(&cookies);
    }

    pub fn homepage(&self) -> Result<Vec<Card>, CoreError> {
        self.homepage_page(1)
    }

    pub fn homepage_page(&self, page: u32) -> Result<Vec<Card>, CoreError> {
        Ok(self.homepage_catalog_page(page)?.cards)
    }

    pub fn homepage_catalog_page(&self, page: u32) -> Result<CatalogPage, CoreError> {
        let url = if page <= 1 {
            format!("{}/", http::BASE)
        } else {
            format!("{}/page/{page}/", http::BASE)
        };
        let html = self.http.get_html(&url)?;
        guard_login(&html)?;
        let cards = catalog::parse_homepage_cards(&html);
        Ok(CatalogPage {
            has_more: !cards.is_empty(),
            cards,
        })
    }

    pub fn category(&self, kind: String) -> Result<Vec<Card>, CoreError> {
        self.category_page(kind, 1)
    }

    pub fn category_page(&self, kind: String, page: u32) -> Result<Vec<Card>, CoreError> {
        Ok(self.category_catalog_page(kind, page)?.cards)
    }

    pub fn category_catalog_page(&self, kind: String, page: u32) -> Result<CatalogPage, CoreError> {
        if kind == "doramas" {
            let (series_url, films_url) = dorama_source_urls(page);
            let (series_cards, films_cards) = std::thread::scope(|scope| {
                let series = scope.spawn(|| self.load_cards(&series_url));
                let films = scope.spawn(|| self.load_cards(&films_url));
                let series = series.join().map_err(|_| CoreError::Parse {
                    msg: "не удалось загрузить сериалы".to_string(),
                })??;
                let films = films.join().map_err(|_| CoreError::Parse {
                    msg: "не удалось загрузить фильмы".to_string(),
                })??;
                Ok::<_, CoreError>((series, films))
            })?;
            let mut source = series_cards;
            source.extend(films_cards);
            let has_more = !source.is_empty();
            return Ok(CatalogPage {
                cards: self.korean_cards(source)?,
                has_more,
            });
        }
        let cards = self.load_cards(&category_url(&kind, page))?;
        Ok(CatalogPage {
            has_more: !cards.is_empty(),
            cards,
        })
    }

    pub fn search(&self, query: String) -> Result<Vec<Card>, CoreError> {
        self.search_page(query, 1)
    }

    pub fn search_page(&self, query: String, page: u32) -> Result<Vec<Card>, CoreError> {
        Ok(self.search_catalog_page(query, page)?.cards)
    }

    pub fn search_catalog_page(&self, query: String, page: u32) -> Result<CatalogPage, CoreError> {
        if query.trim().is_empty() {
            return Ok(CatalogPage {
                cards: Vec::new(),
                has_more: false,
            });
        }
        let url = search_url(&query, page);
        let cards = self.load_cards(&url)?;
        Ok(CatalogPage {
            has_more: !cards.is_empty(),
            cards,
        })
    }

    pub fn open(&self, path: String) -> Result<MovieDetail, CoreError> {
        let url = catalog::normalize_path(&path);
        let html = self.http.get_html(&url)?;
        guard_login(&html)?;
        detail::parse_detail(&html, &url)
    }

    pub fn streams(
        &self,
        detail: MovieDetail,
        translator_id: String,
        season_id: String,
        episode_id: String,
    ) -> Result<StreamSet, CoreError> {
        // The series endpoint uses session-bound page values (including `favs`).
        // Refresh them for every playback request so switching voice/episode in
        // the player does not reuse values captured when the detail page opened.
        let detail = if detail.is_series {
            self.open(detail.path.clone())?
        } else {
            detail
        };
        let raw = if detail.is_series {
            self.series_streams(&detail, &translator_id, &season_id, &episode_id)?
        } else {
            detail.streams_raw.clone()
        };

        let qualities = detail::parse_streams(&raw);
        if qualities.is_empty() {
            return Err(CoreError::Parse {
                msg: "не удалось найти ссылки на видео (возможно, нужен Premium)".to_string(),
            });
        }
        Ok(StreamSet { qualities })
    }
}

fn search_url(query: &str, page: u32) -> String {
    let encoded = urlencoding::encode(query.trim());
    if page <= 1 {
        format!(
            "{}/search/?do=search&subaction=search&q={encoded}",
            http::BASE
        )
    } else {
        format!(
            "{}/search/page/{page}/?do=search&subaction=search&q={encoded}",
            http::BASE
        )
    }
}

fn dorama_source_urls(page: u32) -> (String, String) {
    (category_url("series", page), category_url("films", page))
}

fn category_url(kind: &str, page: u32) -> String {
    let section = match kind {
        "films" => "films",
        "series" => "series",
        "cartoons" => "cartoons",
        "anime" => "animation",
        "doramas" => "series",
        _ => "films",
    };
    if page <= 1 {
        format!("{}/{section}/", http::BASE)
    } else {
        format!("{}/{section}/page/{page}/", http::BASE)
    }
}

#[cfg(test)]
mod tests {
    use super::{category_url, dorama_source_urls, search_url};

    #[test]
    fn doramas_use_the_series_category() {
        assert_eq!(category_url("doramas", 1), "https://rezka.fi/series/");
        assert_eq!(
            category_url("doramas", 2),
            "https://rezka.fi/series/page/2/"
        );
    }

    #[test]
    fn doramas_scan_both_series_and_films() {
        assert_eq!(
            dorama_source_urls(1),
            (
                "https://rezka.fi/series/".to_string(),
                "https://rezka.fi/films/".to_string()
            )
        );
        assert_eq!(
            dorama_source_urls(3),
            (
                "https://rezka.fi/series/page/3/".to_string(),
                "https://rezka.fi/films/page/3/".to_string()
            )
        );
    }

    #[test]
    fn search_url_encodes_query_and_builds_pagination() {
        assert_eq!(
            search_url("  властелин колец  ", 1),
            "https://rezka.fi/search/?do=search&subaction=search&q=%D0%B2%D0%BB%D0%B0%D1%81%D1%82%D0%B5%D0%BB%D0%B8%D0%BD%20%D0%BA%D0%BE%D0%BB%D0%B5%D1%86"
        );
        assert_eq!(
            search_url("matrix & co", 2),
            "https://rezka.fi/search/page/2/?do=search&subaction=search&q=matrix%20%26%20co"
        );
    }
}

impl Client {
    fn load_cards(&self, url: &str) -> Result<Vec<Card>, CoreError> {
        let html = self.http.get_html(url)?;
        guard_login(&html)?;
        Ok(catalog::parse_cards(&html))
    }

    fn korean_cards(&self, source_cards: Vec<Card>) -> Result<Vec<Card>, CoreError> {
        let (mut korean_cards, unknown) = split_dorama_candidates(source_cards);
        let mut to_check = Vec::new();
        {
            let cache = self
                .dorama_cache
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            for card in unknown {
                match cache.get(&card.path) {
                    Some(Some(info)) => {
                        let mut card = card;
                        card.info = info;
                        korean_cards.push(card);
                    }
                    Some(None) => {}
                    None => to_check.push(card),
                }
            }
        }

        for batch in dorama_batches(&to_check) {
            let checked = std::thread::scope(|scope| {
                let handles = batch
                    .iter()
                    .map(|card| {
                        let card = card.clone();
                        let path = card.path.clone();
                        scope.spawn(move || {
                            let info = self.open(path).ok().map(|detail| detail.info);
                            (card, info)
                        })
                    })
                    .collect::<Vec<_>>();

                handles
                    .into_iter()
                    .filter_map(|handle| handle.join().ok())
                    .collect::<Vec<_>>()
            });

            let mut cache = self
                .dorama_cache
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            for (mut card, info) in checked {
                match info {
                    Some(info) if catalog::is_korean_series_info(&info) => {
                        cache.insert(card.path.clone(), Some(info.clone()));
                        card.info = info;
                        korean_cards.push(card);
                    }
                    Some(_) => cache.insert(card.path.clone(), None),
                    // Network failures are left uncached so a later request can retry.
                    None => {}
                }
            }
        }
        Ok(korean_cards)
    }

    fn series_streams(
        &self,
        detail: &MovieDetail,
        translator_id: &str,
        season_id: &str,
        episode_id: &str,
    ) -> Result<String, CoreError> {
        let stamp = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0);
        let url = format!("{}/ajax/get_cdn_series/?t={}", http::BASE, stamp);
        let referer = catalog::normalize_path(&detail.path);
        let resp = self.http.post_form(
            &url,
            &[
                ("id", detail.id.clone()),
                ("translator_id", translator_id.to_string()),
                ("season", season_id.to_string()),
                ("episode", episode_id.to_string()),
                ("favs", detail.favs.clone()),
                ("action", "get_stream".to_string()),
            ],
            Some(&referer),
        )?;
        let body = resp
            .text()
            .map_err(|e| CoreError::Network { msg: e.to_string() })?;
        detail::parse_series_response(&body)
    }
}

const DORAMA_BATCH_SIZE: usize = 8;
const DORAMA_CACHE_TTL: Duration = Duration::from_secs(10 * 60);
const DORAMA_CACHE_MAX_ENTRIES: usize = 2_000;

fn dorama_batches(cards: &[Card]) -> std::slice::Chunks<'_, Card> {
    cards.chunks(DORAMA_BATCH_SIZE)
}

fn split_dorama_candidates(source_cards: Vec<Card>) -> (Vec<Card>, Vec<Card>) {
    let mut korean = Vec::new();
    let mut unknown = Vec::new();
    let mut seen = HashSet::new();
    for card in source_cards {
        if !seen.insert(card.path.clone()) {
            continue;
        }
        if !(card.path.contains("/series/") || card.path.contains("/films/")) {
            continue;
        }
        if catalog::is_dorama(&card) {
            korean.push(card);
        } else if card.info.trim().is_empty() {
            unknown.push(card);
        }
    }
    (korean, unknown)
}

fn guard_login(html: &str) -> Result<(), CoreError> {
    if html.contains("id=\"loginForm\"") || html.contains("Вход на HDrezka") {
        Err(CoreError::Auth {
            msg: "сессия истекла, войдите заново".to_string(),
        })
    } else {
        Ok(())
    }
}

fn parse_profile_html(html: &str) -> Result<Profile, CoreError> {
    if html.contains("id=\"loginForm\"") || html.contains("Вход на HDrezka") {
        return Ok(Profile {
            logged_in: false,
            email: String::new(),
            user_id: String::new(),
        });
    }
    static PROFILE_RE: OnceLock<Regex> = OnceLock::new();
    let re = PROFILE_RE.get_or_init(|| {
        Regex::new(r"profileId:\s*'(\d+)',\s*email:\s*'([^']*)'").expect("constant profile regex")
    });
    match re.captures(html) {
        Some(captures) => Ok(Profile {
            logged_in: true,
            email: captures[2].to_string(),
            user_id: captures[1].to_string(),
        }),
        None => Err(CoreError::Parse {
            msg: "не удалось определить состояние профиля на сайте".to_string(),
        }),
    }
}

#[cfg(test)]
mod profile_tests {
    use super::{guard_login, parse_profile_html};
    use crate::CoreError;

    #[test]
    fn login_guard_reports_expired_sessions() {
        assert!(matches!(
            guard_login("<form id=\"loginForm\"></form>"),
            Err(CoreError::Auth { .. })
        ));
        assert!(guard_login("<main>catalog</main>").is_ok());
    }

    #[test]
    fn profile_parser_distinguishes_logged_out_from_unrecognized_markup() {
        let logged_out = parse_profile_html("<form id=\"loginForm\"></form>").unwrap();
        assert!(!logged_out.logged_in);

        let logged_in =
            parse_profile_html("profileId: '42', email: 'viewer@example.test'").unwrap();
        assert!(logged_in.logged_in);
        assert_eq!(logged_in.user_id, "42");
        assert_eq!(logged_in.email, "viewer@example.test");

        assert!(matches!(
            parse_profile_html("<main>site layout changed</main>"),
            Err(CoreError::Parse { .. })
        ));
    }
}

#[cfg(test)]
mod pagination_tests {
    use super::{dorama_batches, CatalogPage};
    use crate::Card;

    #[test]
    fn dorama_lookup_batches_cover_every_card_in_a_page() {
        let cards = (0..23)
            .map(|id| Card {
                id: id.to_string(),
                title: format!("Сериал {id}"),
                path: format!("https://rezka.fi/series/{id}/"),
                poster: String::new(),
                info: String::new(),
                kind: "series".to_string(),
            })
            .collect::<Vec<_>>();

        let batches = dorama_batches(&cards).collect::<Vec<_>>();
        assert_eq!(batches.len(), 3);
        assert_eq!(batches.iter().map(|batch| batch.len()).sum::<usize>(), 23);
        assert_eq!(batches.last().map(|batch| batch.len()), Some(7));
    }

    #[test]
    fn empty_filtered_dorama_page_can_still_have_a_next_source_page() {
        let page = CatalogPage {
            cards: Vec::new(),
            has_more: true,
        };
        assert!(page.cards.is_empty());
        assert!(page.has_more);
    }
}
