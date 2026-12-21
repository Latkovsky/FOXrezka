use reqwest::blocking::{Client as HttpClient, Response};
use reqwest::header::{
    HeaderMap, HeaderValue, ACCEPT, ACCEPT_LANGUAGE, COOKIE, REFERER, USER_AGENT,
};
use std::collections::BTreeMap;
use std::sync::{Mutex, MutexGuard};
use std::time::Duration;

use crate::CoreError;

pub const BASE: &str = "https://rezka.fi";
pub const UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 \
    (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

pub struct Http {
    client: HttpClient,
    cookies: Mutex<BTreeMap<String, String>>,
}

impl Http {
    pub fn new() -> Self {
        let mut headers = HeaderMap::new();
        headers.insert(USER_AGENT, HeaderValue::from_static(UA));
        headers.insert(
            ACCEPT,
            HeaderValue::from_static(
                "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,\
                 image/webp,*/*;q=0.8",
            ),
        );
        headers.insert(
            ACCEPT_LANGUAGE,
            HeaderValue::from_static("ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7"),
        );

        let client = HttpClient::builder()
            .default_headers(headers)
            .redirect(reqwest::redirect::Policy::limited(10))
            .timeout(Duration::from_secs(25))
            .build()
            .expect("failed to build http client");

        Self {
            client,
            cookies: Mutex::new(BTreeMap::new()),
        }
    }

    fn cookie_header(&self) -> Option<String> {
        let map = self.cookie_map();
        if map.is_empty() {
            None
        } else {
            Some(
                map.iter()
                    .map(|(k, v)| format!("{k}={v}"))
                    .collect::<Vec<_>>()
                    .join("; "),
            )
        }
    }

    fn store_cookies(&self, resp: &Response) {
        let mut map = self.cookie_map();
        for value in resp.headers().get_all("set-cookie") {
            if let Ok(raw) = value.to_str() {
                let pair = raw.split(';').next().unwrap_or("").trim();
                if let Some((name, val)) = pair.split_once('=') {
                    let name = name.trim();
                    if !name.is_empty() {
                        let value = val.trim();
                        if value.is_empty() {
                            map.remove(name);
                        } else {
                            map.insert(name.to_string(), value.to_string());
                        }
                    }
                }
            }
        }
    }

    fn finish(&self, resp: Response) -> Result<Response, CoreError> {
        self.store_cookies(&resp);
        let status = resp.status();
        if status.is_success() {
            Ok(resp)
        } else {
            Err(CoreError::Network {
                msg: format!("HTTP {}", status.as_u16()),
            })
        }
    }

    pub fn get(&self, url: &str) -> Result<Response, CoreError> {
        let url = validate_site_url(url)?;
        for attempt in 0..3 {
            let mut req = self.client.get(url.clone());
            if let Some(cookies) = self.cookie_header() {
                req = req.header(COOKIE, cookies);
            }
            if let Some(referer) = url_referer(url.as_str()) {
                req = req.header(REFERER, referer);
            }
            let resp = req.send().map_err(net)?;
            if resp.status() == reqwest::StatusCode::SERVICE_UNAVAILABLE && attempt < 2 {
                std::thread::sleep(Duration::from_millis(750 * (attempt + 1)));
                continue;
            }
            return self.finish(resp);
        }
        Err(CoreError::Network {
            msg: "не удалось выполнить запрос после повторных попыток".to_string(),
        })
    }

    pub fn get_html(&self, url: &str) -> Result<String, CoreError> {
        self.get(url)?
            .text()
            .map_err(|e| CoreError::Network { msg: e.to_string() })
    }

    pub fn post_form(
        &self,
        url: &str,
        form: &[(&str, String)],
        referer: Option<&str>,
    ) -> Result<Response, CoreError> {
        let url = validate_site_url(url)?;
        let mut req = self
            .client
            .post(url)
            .header("X-Requested-With", "XMLHttpRequest");
        if let Some(cookies) = self.cookie_header() {
            req = req.header(COOKIE, cookies);
        }
        if let Some(referer) = referer {
            req = req.header(REFERER, referer);
        }
        let resp = req.form(form).send().map_err(net)?;
        self.finish(resp)
    }

    pub fn clear_cookies(&self) {
        self.cookie_map().clear();
    }

    pub fn export_cookies(&self) -> String {
        self.cookie_header().unwrap_or_default()
    }

    pub fn import_cookies(&self, raw: &str) {
        let mut imported = BTreeMap::new();
        for part in raw.split(';') {
            let part = part.trim();
            if let Some((name, val)) = part.split_once('=') {
                let name = name.trim();
                if !name.is_empty() {
                    imported.insert(name.to_string(), val.trim().to_string());
                }
            }
        }
        *self.cookie_map() = imported;
    }

    fn cookie_map(&self) -> MutexGuard<'_, BTreeMap<String, String>> {
        self.cookies
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
    }
}

fn net(err: reqwest::Error) -> CoreError {
    CoreError::Network {
        msg: err.to_string(),
    }
}

fn validate_site_url(raw: &str) -> Result<reqwest::Url, CoreError> {
    let url = reqwest::Url::parse(raw).map_err(|_| CoreError::Network {
        msg: "некорректный адрес сайта".to_string(),
    })?;
    let is_site_host = url
        .host_str()
        .is_some_and(|host| host.eq_ignore_ascii_case("rezka.fi"));
    if url.scheme() != "https"
        || !is_site_host
        || url.username() != ""
        || url.password().is_some()
        || url.port().is_some_and(|port| port != 443)
    {
        return Err(CoreError::Network {
            msg: "запрос отклонён: разрешён только HTTPS адрес rezka.fi".to_string(),
        });
    }
    Ok(url)
}

fn url_referer(url: &str) -> Option<HeaderValue> {
    if url.contains("/ajax/") {
        Some(HeaderValue::from_static(BASE))
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::{validate_site_url, Http};

    #[test]
    fn accepts_only_https_site_urls() {
        assert!(validate_site_url("https://rezka.fi/films/").is_ok());
        assert!(validate_site_url("https://REZKA.FI/search/").is_ok());
        assert!(validate_site_url("http://rezka.fi/").is_err());
        assert!(validate_site_url("https://rezka.fi.evil.example/").is_err());
        assert!(validate_site_url("https://evil.example/").is_err());
        assert!(validate_site_url("https://user@rezka.fi/").is_err());
        assert!(validate_site_url("https://rezka.fi:444/").is_err());
    }

    #[test]
    fn cookie_import_export_and_logout_preserve_session_boundaries() {
        let http = Http::new();
        http.import_cookies("z=last; session=opaque=value; ignored=");
        assert_eq!(
            http.export_cookies(),
            "ignored=; session=opaque=value; z=last"
        );

        http.import_cookies("replacement=current");
        assert_eq!(http.export_cookies(), "replacement=current");

        http.clear_cookies();
        assert!(http.export_cookies().is_empty());
    }
}
