# Contributing

`main` is protected. Only the two owners can push to it directly. Everyone else works through pull requests.

## Making a change

1. Fork the repository on GitHub (the **Fork** button), then clone your fork.
2. Create a branch for your change: `git checkout -b my-change`.
3. Build and test locally (see the README): `./gradlew build`, then `./gradlew runServer` / `./gradlew runClient`.
4. Push the branch to your fork and open a pull request against `main`.
5. The **build** check runs on your pull request and must pass.
6. One of the owners reviews it. It can only be merged once an owner approves it.

Keep pull requests focused on one thing, and describe what you tested.

## Versions and releases

Don't edit the version number. When a pull request is merged into `main`, a release is built and published automatically with the next patch version (0.4.3 → 0.4.4) and the jars attached.

For a bigger jump, put `#minor` (0.4.3 → 0.5.0) or `#major` (0.4.3 → 1.0.0) in the merge commit message.
