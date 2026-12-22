//! Android network adapter for calls made by the original Aeri search parser.
pub fn http() -> reqwest::Client { reqwest::Client::new() }
