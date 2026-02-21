# Changelog

All notable changes to the Android Solid Services project are documented here.

## [Unreleased]

### Fixed

- **Token refresh when expired**: The app now reliably refreshes the Solid auth token when it expires or is about to expire.
  - `AuthenticatorImplementation.needsTokenRefresh()` is now null-safe: it no longer throws when `lastTokenResponse` or `accessTokenExpirationTime` is null, and treats missing data as "needs refresh" so that refresh is attempted.
  - Added a 10-second grace period (`TOKEN_REFRESH_GRACE_MS`) before expiry so the token is refreshed proactively.
- **Retry on 401 Unauthorized**: When the Solid server returns 401 (e.g. token expired on server side or clock skew), the client now performs a token refresh and retries the request once for read, create, and delete operations.
- **Force refresh API**: Added `Authenticator.performTokenRefresh()` so callers can force a token refresh (used internally for 401 retry).
