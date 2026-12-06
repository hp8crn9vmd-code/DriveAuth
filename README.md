# DriveAuth

Turn an Android phone into the car's computer. DriveAuth runs a virtual desktop on the phone and shows it on the
car's head unit, with a built-in car launcher (dock, split windows, music, OBD-II, notifications and calls).

Status: early development. See [docs/SPEC.md](docs/SPEC.md) for the functional specification and milestones.

## Principles

- Clean-room: written from our own functional specification. No code or assets from proprietary apps.
- No CarPlay, no HiCar authentication, no vendor certificates or keys.
- Third-party code only under compatible licenses (AGPL-3.0, GPL-3.0, Apache-2.0, MIT, BSD), listed in
  [NOTICE](NOTICE).
- English UI.

## Build

```
./gradlew :app:assembleDebug
```

Requires JDK 17 and the Android SDK.

## License

Copyright (C) 2026 DriveAuth contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU Affero General
Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option)
any later version. See [LICENSE](LICENSE).
