//! Signed-in Aeri session placeholder: the original secure session and credential
//! management cannot be assumed available on Android without a Keystore adapter.
//! All signed-in requests currently fail explicitly, never silently downgrade.
#[derive(Clone)]
pub struct Session;

// The original parser's signed-in tests name this method. The adapter cannot create
// a signed-in session until a supported provider credential is available.
impl Session { pub fn channel(&self) -> Option<&str> { None } }
