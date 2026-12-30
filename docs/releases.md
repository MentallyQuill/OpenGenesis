# Preparing a release

See the [0.8.0 release notes](0.8.0.md) and [published releases](https://github.com/MentallyQuill/OpenGenesis/releases) for availability. [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases) supports binary assets. Hosting capability does not establish distribution rights. Review [GitHub’s terms](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service) and the [US Connected Services agreement](https://owners.genesis.com/us/en/terms-and-conditions.html) for the proposed use. Resolve uncertainty with the rights holder or qualified counsel.

## Before uploading anything

- [ ] Resolve the [component and artwork inventory](../THIRD_PARTY.md), including screenshots before pushing promotional material to a public repository.
- [ ] Check the agreement applicable to the target accounts, third-party client access, brand use and any embedded service identifiers. Record approval or replace restricted material.
- [ ] Run the [CI and device checks](../SECURITY.md). Review permissions, background work, privacy disclosures, cancellation and sign-out. Inspect the packaged files for secrets and verify notices.
- [ ] Test fresh installation and upgrades on both architectures. Record model-specific evidence and exclusions. Verify a recovery path without promising a downgrade.
- [ ] Increment versionCode, set versionName, update the changelog, remove private-only guidance only when cleared, and prepare reviewed notes from the [template](release-notes.md).
- [ ] Use a clean trusted checkout of the reviewed tag. Verify the remote tag points to the same commit. Keep the dedicated signing key outside the checkout and GitHub Actions.

## Local automation

On Windows install the [build prerequisites](build.md#connected-owner-build), prepare the pinned adapter, set ANDROID_HOME and supply the [four signing variables](../SECURITY.md#signing-and-verifying-an-owner-release) via a secret manager. Set TRUSTED_SIGNER_SHA256 to the independently recorded certificate digest, 64 hexadecimal characters without separators.

~~~powershell
.\tools\prepare-release.ps1 -Signer $env:TRUSTED_SIGNER_SHA256
~~~

The script runs tests, lint, a clean owner build, manifest and signer checks, then writes the APK checksum alongside the APK. This default path makes no GitHub release. See [manual signing](../SECURITY.md#signing-and-verifying-an-owner-release) on other platforms.

Only after redistribution clearance and a final review of the exact build, create a GitHub draft with the same script. Set RELEASE_TAG to the existing remote tag and RELEASE_NOTES to the completed notes file outside the checkout. Run with authenticated, network-enabled GitHub CLI access.

~~~powershell
.\tools\prepare-release.ps1 -Signer $env:TRUSTED_SIGNER_SHA256 -Draft -Tag $env:RELEASE_TAG -Notes $env:RELEASE_NOTES
~~~

This rebuilds and uploads a signed APK and checksum to a [draft release](https://cli.github.com/manual/gh_release_create). Inspect the actual draft files, verify the signer again and compare the digest before manual publication. If an upload fails, inspect the draft for partial assets. No push, tag or pull request automatically publishes an APK.
