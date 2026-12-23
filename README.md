# Skully

Rajeev's own music app by DevX: Spotify-first (Skully is the remote, the Spotify app plays), plus his own uploaded songs.

- Android app, built by `.github/workflows/build.yml`; each build on `main` becomes a GitHub release with the `.apk`, and the app offers updates from `releases/latest`.
- Spotify login is PKCE on the phone: no secret in this code. The Spotify Client ID in `gradle.properties` is not a secret.
- The signing key is kept here only locked (`keys/skully.jks.enc`); it opens with the `SIGN_PW` Actions secret.
