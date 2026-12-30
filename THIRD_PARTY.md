# Third-party components and artwork

The project owner confirmed redistribution permission for the supplied vehicle artwork, wordmark and backdrop on 2026-12-30. The [GNU Affero General Public License, version 3 only](LICENSE) (AGPL-3.0-only) applies to original OpenGenesis code and documentation. Third-party code and artwork remain subject to their respective terms.

| Component | Source and notice | Review status |
| --- | --- | --- |
| US community adapter | [Pinned source](https://github.com/MarcusTaz/ha_kia_hyundai_USA/tree/5ace3720a006276732336eb31724bd69b5a35555), MIT © 2021 fuatakgun. [Full notice](owner/src/main/assets/licenses/ha-usa.txt) | Notice included in owner assets. Check individual file headers on upgrades. |
| Kotlin, Compose, AndroidX and transitive libraries | [Owner dependencies](owner/build.gradle) and resolved release runtime graph | See the bundled Android notices and Apache 2.0 license. |
| Embedded Python and Chaquopy | [Chaquopy](https://chaquo.com/chaquopy/), Python 3.14, both architectures | Python and Chaquopy licenses are included in the APK. |
| Python packages | [Pinned wheel hashes](tools/community/requirements.txt) | The [APK checker](tools/check_owner_apk.py) compares packaged versions, notices and the certifi certificate bundle with verified wheels. |
| Vehicle silhouettes, wordmark and gallery | Supplied V097 HTML prototype with sample data, Android wordmark paths and crops of the original obsidian backdrop | Owner confirmed permission for APK redistribution. |

## Python packages in the 0.8.1 debug APK

These license labels come from the packaged distribution metadata. Open the APK as a ZIP file, then open `assets/chaquopy/requirements-common.imy` as a ZIP file. Each package has a `.dist-info` folder containing its metadata and license files.

| Packages | License reported by package |
| --- | --- |
| aiohappyeyeballs 2.7.1 | PSF-2.0 |
| aiohttp 3.14.5, including llhttp | Apache-2.0 and MIT |
| aiosignal 1.4.0, frozenlist 1.8.0, multidict 7.3.0, propcache 0.5.4, yarl 1.25.1 | Apache-2.0 |
| attrs 26.1.0, pytz 2026.6 | MIT |
| certifi 2026.11.20 | MPL-2.0 |
| idna 3.22 | BSD-3-Clause |

The ARM64 and x86_64 requirements archives contain native aiohttp modules. Their license files are in the common archive. Research references in [early notes](docs/research.md) are not a list of shipped code.

## Distribution review

The [US Connected Services agreement](https://owners.genesis.com/us/en/terms-and-conditions.html) addresses accounts, mobile application content and trademarks. This review did not establish authorization to distribute a third-party client or reuse service identifiers. Confirm the terms applicable to the target accounts and review the origin of artwork and branding separately from the software licenses.

Before publication, reconcile the APK contents with the inventory. Include required notices, attribution, license texts and any required corresponding source or offers. Record evidence for each item and review the [release checklist](docs/releases.md).
