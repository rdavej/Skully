# Skully

Rajeev's own music app by DevX: Spotify-first (Skully is the remote, the Spotify app plays), plus his own uploaded songs.

- Android app, built by `.github/workflows/build.yml`; each build on `main` becomes a GitHub release with the `.apk`, and the app offers updates from `releases/latest`.
- Spotify login is PKCE on the phone: no secret in this code. The Spotify Client ID in `gradle.properties` is not a secret.
- The signing key is kept here only locked (`keys/skully.jks.enc`); it opens with the `SIGN_PW` Actions secret.
- Mini Atlas (`Atlas.java`): his own assistant's server picks from his own songs by mood. The sign-in stays on the phone and only opens Skully's part of her. Only his own songs' names are sent; never anything from Spotify, because its rules don't allow its content in an AI.
