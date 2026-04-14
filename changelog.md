# Changelog

All notable changes to the Android Solid Services project are documented here.

## [Unreleased]

### Added

- **Login with Custom OIDC Issuer**: New text field and button on the Login screen allowing users to enter any OIDC issuer URL (e.g. a local JSS instance at `http://192.168.1.100:3000`). This enables authentication against self-hosted Solid servers with built-in IDPs, in addition to the existing Inrupt and SolidCommunity buttons.
  - `LoginViewModel.loginWithCustomOidcIssuer()` -- delegates to the existing `createAuthenticationIntentWithOidcIssuer()` which already handles arbitrary OIDC issuers
  - `Login.kt` -- new "Login with Custom IDP" UI section with divider, input field, and button; Column is now scrollable to accommodate the additional controls
  - New string resources: `oidc_issuer_input_hint`, `login_with_custom_idp`
- **Cleartext HTTP traffic support**: Added `network_security_config.xml` with `cleartextTrafficPermitted="true"` and `android:usesCleartextTraffic="true"` in the manifest. Required for connecting to local Solid servers (e.g. JSS) running without SSL during development.
- **Custom AppAuth ConnectionBuilder**: Replaced AppAuth's `DefaultConnectionBuilder` (which hard-rejects HTTP with `IllegalArgumentException: only https connections are permitted`) with a custom `ConnectionBuilder` that allows both HTTP and HTTPS. Configured via `AppAuthConfiguration.Builder().setConnectionBuilder(...)` when constructing the `AuthorizationService`. Without this, client registration and token requests to HTTP-only servers would crash the app.

### Fixed

- **Manual OIDC discovery fetch for HTTP support**: AppAuth v0.11.1's `AuthorizationServiceConfiguration.fetchFromIssuer()` does not accept a custom `ConnectionBuilder` -- it always uses `DefaultConnectionBuilder` which rejects HTTP URLs. Replaced the call with a manual HTTP fetch of the `/.well-known/openid-configuration` document using our custom `HTTP_AND_HTTPS_CONNECTION_BUILDER`, then constructing `AuthorizationServiceConfiguration` from the parsed `AuthorizationServiceDiscovery`. This fixes `IllegalArgumentException: only https connections are permitted` crashes during OIDC discovery against HTTP-only Solid servers (e.g. local JSS).
- **NullPointerException in `submitAuthorizationResponse`**: After the OIDC authorization redirect, the token exchange result was ignored, `getUserInfoFromIdToken()` returned `null` (e.g. when JSS returns no `id_token` or token exchange fails), and `profile.userInfo!!.webId` crashed with NPE. Fixed by: (1) checking the `requestToken()` result for errors before proceeding, (2) making `getUserInfoFromIdToken()` null-safe on `idToken`, (3) replacing the `!!` operator with a descriptive exception, and (4) wrapping the call in `LoginViewModel` with try-catch so errors surface as UI messages instead of fatal crashes.
- **Login error messages not displayed**: The Login screen never showed `loginBrowserIntentErrorMessage` to the user, so authentication failures after the browser redirect were silent -- the user just saw the login form again with no indication of what went wrong. Added error text display (in `MaterialTheme.colorScheme.error`) at the top of the login form.
- **Manual token exchange bypassing AppAuth ID token validation**: AppAuth v0.11.1 hardcodes `IdToken.validate()` → `Issuer must be an https URL`, which rejects HTTP issuers like local JSS. Replaced `authService.performTokenRequest()` in both `requestToken()` and `refreshToken()` with a manual HTTP POST to the token endpoint using our `HTTP_AND_HTTPS_CONNECTION_BUILDER`. The response JSON is parsed into a `TokenResponse` via `buildTokenResponse()`, completely skipping the issuer scheme check. This also consolidates both methods through a shared `performManualTokenRequest()` helper.
- **Resilient WebID profile fetching**: `getWebIdProfile()` now tries the Inrupt `SolidSyncClient` first, and if that fails (e.g. HTTP URL not supported), falls back to a manual HTTP fetch using `HTTP_AND_HTTPS_CONNECTION_BUILDER`. The manual fetch requests `text/turtle` (preferred) or `application/ld+json`, parses the RDF via `RdfSerializer`, and constructs the `WebId` object. Also, the WebID profile fetch is now non-fatal: if it fails after login, the user is still logged in (`userInfo` is saved), and the error is logged as a warning.
- **Diagnostic logging for auth flow**: Added `Log.d`/`Log.e` statements (tag `AuthenticatorImpl`) throughout `submitAuthorizationResponse`, `getWebIdProfile`, and related methods to trace exactly where the OIDC flow fails (token exchange, user info extraction, or WebID profile fetch).

### Changed

- **Flexible client authentication**: Rewrote `getClientAuthentication()` in `AuthenticatorImplementation` to select the authentication method based on the `tokenEndpointAuthMethod` from the registration response, not just the presence of a `client_secret`. `oidc-provider` (used by JSS) generates a `client_secret` for ALL dynamically registered clients -- even when `token_endpoint_auth_method` is `"none"`. The old check (`if secret != null → ClientSecretBasic`) caused `invalid_client: client authentication failed` errors because the server expected no authentication but received a Basic auth header. Now correctly uses `NoClientAuthentication` when the method is `"none"`, `ClientSecretPost` for `"client_secret_post"`, and `ClientSecretBasic` for other methods.
- **Registration no longer forces `client_secret_basic`**: Removed `setTokenEndpointAuthenticationMethod("client_secret_basic")` from the dynamic OIDC registration request, letting the server choose the appropriate auth method. This is more forward-compatible with diverse Solid server implementations.

### Fixed

- **Token refresh when expired**: The app now reliably refreshes the Solid auth token when it expires or is about to expire.
  - `AuthenticatorImplementation.needsTokenRefresh()` is now null-safe: it no longer throws when `lastTokenResponse` or `accessTokenExpirationTime` is null, and treats missing data as "needs refresh" so that refresh is attempted.
  - Added a 10-second grace period (`TOKEN_REFRESH_GRACE_MS`) before expiry so the token is refreshed proactively.
- **Retry on 401 Unauthorized**: When the Solid server returns 401 (e.g. token expired on server side or clock skew), the client now performs a token refresh and retries the request once for read, create, and delete operations.
- **Force refresh API**: Added `Authenticator.performTokenRefresh()` so callers can force a token refresh (used internally for 401 retry).
