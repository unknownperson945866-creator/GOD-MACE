# GitHub publication status

Repository: https://github.com/unknownperson945866-creator/GOD-MACE
Branch: `full-rebuild`

The existing `full-rebuild` branch was created from `main`. The GOD SPEAR MACE Java source package, Paper 1.21.11/Java 21 Maven setup, resource-pack ZIP, configuration and BUILD-REPORT are committed to this branch. `main` was not changed.

To work locally:

```bash
git clone --branch full-rebuild https://github.com/unknownperson945866-creator/GOD-MACE.git
cd GOD-MACE
git status --short
mvn clean package
git push origin full-rebuild
```

Never push to `main`. The current report records Maven/dependency DNS as blocked in the build environment; no JAR or gameplay test is claimed.
