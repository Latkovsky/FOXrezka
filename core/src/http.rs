use reqwest::blocking::{Client as HttpClient, Response};
use reqwest::header::{
    HeaderMap, HeaderValue, ACCEPT, ACCEPT_LANGUAGE, COOKIE, REFERER, RETRY_AFTER, USER_AGENT,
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
            let resp = match req.send() {
                Ok(response) => response,
                Err(error)
                    if attempt < MAX_RETRIES && (error.is_timeout() || error.is_connect()) =>
                {
                    std::thread::sleep(backoff_delay(attempt));
                    continue;
                }
                Err(error) => return Err(net(error)),
            };
            if let Some(wait) = retry_delay(resp.status().as_u16(), resp.headers(), attempt) {
                drop(resp);
                std::thread::sleep(wait);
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

const MAX_RETRIES: usize = 2;

fn retry_delay(status: u16, headers: &HeaderMap, attempt: usize) -> Option<Duration> {
    if attempt >= MAX_RETRIES || !matches!(status, 429 | 500 | 502 | 503 | 504) {
        return None;
    }

    let retry_after = headers
        .get(RETRY_AFTER)
        .and_then(|value| value.to_str().ok())
        .and_then(parse_retry_after);
    let delay = retry_after.unwrap_or_else(|| backoff_delay(attempt));
    (delay <= Duration::from_secs(30)).then_some(delay)
}

fn backoff_delay(attempt: usize) -> Duration {
    Duration::from_millis(400u64.saturating_mul(1 << attempt))
}

fn parse_retry_after(value: &str) -> Option<Duration> {
    if let Ok(seconds) = value.trim().parse::<u64>() {
        return Some(Duration::from_secs(seconds));
    }
    let mut parts = value.split_whitespace();
    let _weekday = parts.next()?;
    let day = parts.next()?.parse::<u32>().ok()?;
    let month = match parts.next()? {
        "Jan" => 1,
        "Feb" => 2,
        "Mar" => 3,
        "Apr" => 4,
        "May" => 5,
        "Jun" => 6,
        "Jul" => 7,
        "Aug" => 8,
        "Sep" => 9,
        "Oct" => 10,
        "Nov" => 11,
        "Dec" => 12,
        _ => return None,
    };
    let year = parts.next()?.parse::<i64>().ok()?;
    let mut time = parts.next()?.split(':');
    let hour = time.next()?.parse::<i64>().ok()?;
    let minute = time.next()?.parse::<i64>().ok()?;
    let second = time.next()?.parse::<i64>().ok()?;
    let days_in_month = match month {
        2 if year % 4 == 0 && (year % 100 != 0 || year % 400 == 0) => 29,
        2 => 28,
        4 | 6 | 9 | 11 => 30,
        _ => 31,
    };
    if parts.next()? != "GMT"
        || day == 0
        || day > days_in_month
        || !(0..=23).contains(&hour)
        || !(0..=59).contains(&minute)
        || !(0..=60).contains(&second)
    {
        return None;
    }

    let adjusted_year = year - i64::from(month <= 2);
    let era = adjusted_year.div_euclid(400);
    let year_of_era = adjusted_year - era * 400;
    let shifted_month = i64::from(month) + if month > 2 { -3 } else { 9 };
    let day_of_year = (153 * shifted_month + 2) / 5 + i64::from(day) - 1;
    let day_of_era = year_of_era * 365 + year_of_era / 4 - year_of_era / 100 + day_of_year;
    let days_since_epoch = era * 146_097 + day_of_era - 719_468;
    let timestamp = days_since_epoch * 86_400 + hour * 3_600 + minute * 60 + second;
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .as_secs() as i64;
    Some(Duration::from_secs(
        timestamp.saturating_sub(now).max(0) as u64
    ))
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
    use super::{parse_retry_after, retry_delay, validate_site_url, Http};
    use reqwest::header::{HeaderMap, HeaderValue, RETRY_AFTER};
    use std::time::Duration;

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

    #[test]
    fn retries_transient_statuses_with_bounded_exponential_backoff() {
        assert_eq!(
            retry_delay(503, &HeaderMap::new(), 0),
            Some(Duration::from_millis(400))
        );
        assert_eq!(
            retry_delay(503, &HeaderMap::new(), 1),
            Some(Duration::from_millis(800))
        );
        assert_eq!(retry_delay(503, &HeaderMap::new(), 2), None);
        assert_eq!(retry_delay(404, &HeaderMap::new(), 0), None);
        assert_eq!(
            retry_delay(429, &HeaderMap::new(), 0),
            Some(Duration::from_millis(400))
        );
    }

    #[test]
    fn honors_retry_after_seconds_and_http_dates() {
        let mut headers = HeaderMap::new();
        headers.insert(RETRY_AFTER, HeaderValue::from_static("12"));
        assert_eq!(retry_delay(429, &headers, 0), Some(Duration::from_secs(12)));
        headers.insert(RETRY_AFTER, HeaderValue::from_static("120"));
        assert_eq!(retry_delay(429, &headers, 0), None);
        assert_eq!(parse_retry_after("2"), Some(Duration::from_secs(2)));
        assert!(parse_retry_after("Wed, 21 Oct 2037 07:28:00 GMT").is_some());
        assert_eq!(parse_retry_after("Wed, 31 Feb 2037 07:28:00 GMT"), None);
        assert_eq!(parse_retry_after("invalid"), None);
    }
}
