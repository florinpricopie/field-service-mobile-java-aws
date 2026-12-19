# Mobile testing

## Jest

Install the workspace dependencies with `npm ci --ignore-scripts`. Run the mobile unit and integration suite from the repository root.

```bash
npm run test:mobile
npm run lint
npm run typecheck
```

Jest uses the Expo 58 preset and React Native Testing Library. The suite covers JSON validation, session restoration and expiry, late responses after sign-out, dispatch conflicts, photo selection, duplicate actions and safe report retries. The saved-photo tests cover direct image loading without API credentials, nullable URLs, one automatic authenticated refresh, manual reload, and discarding late responses after navigation or logout. It uses in-process HTTP and device doubles. TypeScript checks the app and its test files. Mobile ESLint checks the feature import boundaries. [Test sources](../apps/mobile/test)

## Maestro with Expo Go

Use Node.js 24.3 or later in the 24.x series, Maven with Java 21, AWS SAM CLI, a running local Docker engine with Compose 2.24.4 or newer, and Maestro CLI 2.14.0 on `PATH`. CI uses SAM CLI 1.175.0. [Maestro CLI 2.14.0 release](https://github.com/mobile-dev-inc/Maestro/releases/tag/cli-2.14.0)

On macOS, boot the **iPhone 17 Pro** simulator and install the **Expo Go SDK 58 simulator build**. If several matching simulators are booted, set `E2E_DEVICE` to the intended simulator's UDID from `xcrun simctl list devices booted`. [Expo Go downloads](https://expo.dev/go?device=false&platform=ios&sdkVersion=58)

```bash
npm ci --ignore-scripts
npm run test:e2e
```

For Android, boot an emulator with Expo Go SDK 58 installed and make `adb` available. Set `E2E_DEVICE` if multiple emulators are connected. The emulator accesses the host services through `10.0.2.2`. [Expo Go downloads for Android emulators](https://expo.dev/go?device=false&platform=android&sdkVersion=58)

```bash
npm run test:e2e -- --android
```

The runner creates a Compose project with its own network, Mongo database and S3Mock bucket. It seeds the database with the existing demo seed, builds and runs the root SAM template, then starts Metro from a temporary copy of the mobile project with a unique Expo Go identity. Before opening the test project, Maestro stops Expo Go on the selected simulator or emulator, closing any open project while preserving its saved data. The launch URL suppresses the developer menu and onboarding for the run, and the flow handles the iOS link confirmation when it appears. [Maestro stopApp](https://docs.maestro.dev/reference/commands-available/stopapp) · [Expo SDK 58 launch URLs](https://expo.dev/changelog/sdk-58)

Jamie signs in and claims **Outdoor tap leaking**. Maestro waits for the company list to refresh, selects that order by ID and verifies the detail title before assigning it to Alex. Alex starts the order, enters a note, uses **Attach demo photo** and submits the report. Maestro returns to the list, reopens the order and verifies the exact saved note and the single `report-saved-photo-loaded` marker. The authenticated detail supplies a fresh signed URL, and the app loads the image directly from S3Mock with image caching disabled. [Maestro flow](../.maestro/manager-to-technician.yml)

The runner stops its Metro and SAM processes and removes its temporary project and Compose resources on exit. It prints the path to the retained logs, JUnit report and Maestro screenshots. Set `E2E_ARTIFACTS_DIR` to choose their parent directory.

## GitHub Actions

Both CI jobs require a public repository. The verification job runs mobile lint, TypeScript, Jest, Maven with the `integration-tests` profile, MongoDB migration tests and the 19 SAM HTTP tests. The mobile E2E job uses a fresh Android API 36 emulator on Ubuntu, installs pinned Expo Go 58.0.6 and Maestro 2.14.0 builds, and uploads the reports and logs produced by the runner. [CI workflow](../.github/workflows/ci.yml) · [HTTP suite](java-testing.md#sam-http-contracts)
