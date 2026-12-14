# Playing on the RuneJS dynamic quests server

This branch builds the client for the dynamic quests research server (`home.henning.tech`), with the server's
address and public key baked in. Build it yourself rather than running a jar someone sent you:

```
git clone -b dynaquest https://github.com/runejs/refactored-client-435.git
cd refactored-client-435
./gradlew releaseJar
java -jar build/release/RuneJSdynaquest.jar
```

You need a JDK (8 or newer) to build, and Java 8 or newer to play. The first run downloads the game cache from the
server; the client keeps its settings and cache in `~/.runejs-henningtest`. Log in with any username and password:
the first login creates the account. On macOS the GPU renderer is on by default (`gpu.enabled` in
`~/.runejs-henningtest/client.conf.yaml`).

When the server needs a newer client, logging in tells you so: pull this branch and build again.
