# Third-party components and artwork

The project owner confirmed redistribution permission for the supplied vehicle artwork, wordmark and backdrop on 2026-12-30. The [GNU Affero General Public License, version 3 only](LICENSE) (AGPL-3.0-only) applies to original OpenGenesis code and documentation. Third-party code and artwork remain subject to their respective terms.

| Component | Source and notice | Review status |
| --- | --- | --- |
| US community adapter | [Pinned source](https://github.com/MarcusTaz/ha_kia_hyundai_USA/tree/5ace3720a006276732336eb31724bd69b5a35555), MIT © 2021 fuatakgun. [Full notice](owner/src/main/assets/licenses/ha-usa.txt) | Notice included in owner assets. Check individual file headers on upgrades. |
| Kotlin, Compose, AndroidX and transitive libraries | [Owner dependencies](owner/build.gradle) and resolved release runtime graph | See the bundled Android notices and Apache 2.0 license. |
| Embedded Python and Chaquopy | [Chaquopy](https://chaquo.com/chaquopy/), Python 3.14, both architectures | Python and Chaquopy licenses are included in the APK. |
| Python packages | [Pinned wheel hashes](tools/community/requirements.txt) | Inspect wheel metadata, license files and bundled data including the certificate bundle. |
| Vehicle silhouettes, wordmark and gallery | Supplied V097 HTML prototype with sample data, Android wordmark paths and crops of the original obsidian backdrop | Owner confirmed permission for APK redistribution. |

The Python inventory includes aiohappyeyeballs, aiohttp, aiosignal, attrs, certifi, frozenlist, idna, multidict, propcache, pytz and yarl. Review both ABIs. Research references in [early notes](docs/research.md) are not a list of shipped code.

Before publication, reconcile the APK contents with the inventory. Include required notices, attribution, license texts and any required corresponding source or offers. Record evidence for each item and review the [release checklist](docs/releases.md).
