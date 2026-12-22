//! Signed-in Aeri session placeholder: the original secure session and credential
//! management cannot be assumed available on Android without a Keystore adapter.
//! All signed-in requests currently fail explicitly, never silently downgrade.
#[derive(Clone)]
pub struct Session;
