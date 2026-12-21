use rezka_core::Client;
use std::fs;

fn cookie_string(path: &str) -> String {
    let raw = fs::read_to_string(path).unwrap_or_default();
    let mut pairs = Vec::new();
    for line in raw.lines() {
        let line = line.strip_prefix("#HttpOnly_").unwrap_or(line);
        if line.starts_with('#') || line.trim().is_empty() {
            continue;
        }
        let fields: Vec<&str> = line.split('\t').collect();
        if fields.len() >= 7 {
            pairs.push(format!("{}={}", fields[5], fields[6]));
        }
    }
    pairs.join("; ")
}

#[test]
#[ignore = "requires an active Rezka account and a cookies.txt file via REZKA_COOKIES"]
fn live_smoke() {
    let path = std::env::var("REZKA_COOKIES")
        .expect("set REZKA_COOKIES to a local Netscape-format cookies.txt file");
    let client = Client::new();
    client.import_cookies(cookie_string(&path));

    let profile = client.profile().expect("profile");
    assert!(profile.logged_in, "not logged in");

    let films = client
        .category("films".to_string())
        .expect("category films");
    println!("films on first page: {}", films.len());
    assert!(!films.is_empty());

    let series = client
        .category("series".to_string())
        .expect("category series");
    println!("series on first page: {}", series.len());

    let found = client.search("матрица".to_string()).expect("search");
    println!("search results: {}", found.len());
    assert!(!found.is_empty());
    println!("first: {}", found[0].title);

    let movie = client.open(found[0].path.clone()).expect("open movie");
    println!("movie parsed: series={}", movie.is_series);
    let streams = client
        .streams(
            movie.clone(),
            movie.default_translator.clone(),
            movie.default_season.clone(),
            movie.default_episode.clone(),
        )
        .expect("movie streams");
    println!("movie qualities: {}", streams.qualities.len());
    assert!(!streams.qualities.is_empty());

    let series_path = "/series/drama/92807-noktyurn-2026-latest.html".to_string();
    let show = client.open(series_path).expect("open series");
    println!("series parsed: seasons={}", show.seasons.len());
    for s in &show.seasons {
        println!("season parsed: episodes={}", s.episodes.len());
    }
    let st = client
        .streams(
            show.clone(),
            show.default_translator.clone(),
            show.default_season.clone(),
            show.default_episode.clone(),
        )
        .expect("series streams");
    println!("series qualities: {}", st.qualities.len());
    assert!(!st.qualities.is_empty());
}
