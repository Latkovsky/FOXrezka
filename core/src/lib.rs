uniffi::setup_scaffolding!();

mod catalog;
mod detail;
mod http;

use regex::Regex;
use std::sync::Arc;
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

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

#[derive(uniffi::Object)]
pub struct Client {
    http: http::Http,
}

#[uniffi::export]
impl Client {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            http: http::Http::new(),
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
        let url = if page <= 1 {
            format!("{}/", http::BASE)
        } else {
            format!("{}/page/{page}/", http::BASE)
        };
        let html = self.http.get_html(&url)?;
        guard_login(&html)?;
        Ok(catalog::parse_homepage_cards(&html))
    }

    pub fn category(&self, kind: String) -> Result<Vec<Card>, CoreError> {
        self.category_page(kind, 1)
    }

    pub fn category_page(&self, kind: String, page: u32) -> Result<Vec<Card>, CoreError> {
        if kind == "doramas" {
            let page_cards = self.load_cards(&category_url("series", page))?;
            return self.korean_series_cards(page_cards);
        }
        self.load_cards(&category_url(&kind, page))
    }

    pub fn search(&self, query: String) -> Result<Vec<Card>, CoreError> {
        self.search_page(query, 1)
    }

    pub fn search_page(&self, query: String, page: u32) -> Result<Vec<Card>, CoreError> {
        if query.trim().is_empty() {
            return Ok(Vec::new());
        }
        let query = urlencoding::encode(query.trim());
        let url = if page <= 1 {
            format!(
                "{}/search/?do=search&subaction=search&q={query}",
                http::BASE
            )
        } else {
            format!(
                "{}/search/page/{page}/?do=search&subaction=search&q={query}",
                http::BASE
            )
        };
        self.load_cards(&url)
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
    use super::category_url;

    #[test]
    fn doramas_use_the_series_category() {
        assert_eq!(category_url("doramas", 1), "https://rezka.fi/series/");
        assert_eq!(
            category_url("doramas", 2),
            "https://rezka.fi/series/page/2/"
        );
    }
}

impl Client {
    fn load_cards(&self, url: &str) -> Result<Vec<Card>, CoreError> {
        let html = self.http.get_html(url)?;
        guard_login(&html)?;
        Ok(catalog::parse_cards(&html))
    }

    fn korean_series_cards(&self, source_cards: Vec<Card>) -> Result<Vec<Card>, CoreError> {
        let mut korean_cards = Vec::new();
        for batch in source_cards.iter().take(12).collect::<Vec<_>>().chunks(4) {
            let details = std::thread::scope(|scope| {
                let handles = batch
                    .iter()
                    .map(|card| {
                        let card = (*card).clone();
                        scope.spawn(move || {
                            if catalog::is_dorama(&card) {
                                return Ok((card.clone(), card.info.clone()));
                            }
                            let detail = self.open(card.path.clone())?;
                            Ok((card, detail.info))
                        })
                    })
                    .collect::<Vec<_>>();

                handles
                    .into_iter()
                    .map(|handle| {
                        handle.join().map_err(|_| CoreError::Parse {
                            msg: "не удалось проверить страну сериала".to_string(),
                        })?
                    })
                    .collect::<Result<Vec<_>, CoreError>>()
            })?;

            for (mut card, info) in details {
                if catalog::is_korean_series_info(&info) {
                    card.info = info;
                    korean_cards.push(card);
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
