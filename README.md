# Aquila CMS (the platform)

Aquila CMS is a headless content management system (it serves content through a JSON API) that a Java website, built
with Spring Boot, adds as one dependency. This repository is the platform: the CMS itself, and the base that Aquila
modules build on.

The other repositories:

- [`aquila-page`](https://github.com/Aquila-Dev-HQ/aquila-page): the pages module.
- [`aquila-cli`](https://github.com/Aquila-Dev-HQ/aquila-cli): the `aquila` command-line tool, which creates and runs sites.
- [`aquila-demo`](https://github.com/Aquila-Dev-HQ/aquila-demo): a complete site using the platform and every module.
- [`aquila-cms-docs`](https://github.com/Aquila-Dev-HQ/aquila-cms-docs): the documentation site (only a starting point so far).

Licence: Apache License 2.0 (see [`LICENSE`](LICENSE)).

**Release 0.1.0 is on Maven Central.** A site adds one dependency, `dev.aquila-cms:aquila-cms:0.1.0`
(see [the guide](docs/using-aquila-cms.md), section 1), or you let the
[`aquila` tool](https://github.com/Aquila-Dev-HQ/aquila-cli) make a site for you. To work on the platform itself, see
[Building](#building).

## What is in this repository

| Folder | What it is | Who uses it | Shipped as |
|---|---|---|---|
| `aquila-core/` | The base that is not about content: replaceable and extendable entities (`@DefaultEntity`, `@Extends`), module migrations, startup errors | The CMS and every module | Maven jar `dev.aquila-cms:aquila-core` |
| `aquila-cms/` | The CMS: content types, items, drafts and revisions, media, the JSON API, login, and the admin app | A site adds this one dependency; it brings `aquila-core` with it | Maven jar `dev.aquila-cms:aquila-cms` |
| `example-site/` | A small CMS-only site, used by the build as an end-to-end test | Nobody outside this repository | Not shipped |

The admin of `example-site` signs in as `admin` with the password `admin`. That login is for trying things on your own
machine only: never use it on a site that others can reach.

`aquila-cms/` has three parts, built together by its `pom.xml`:

| Part | What it is | Where it ends up |
|---|---|---|
| `aquila-cms/src/` | The Java code | In the jar |
| `aquila-cms/admin/` | The admin app at `/cms/admin/` (Vue) | Built by Vite into the same jar |
| `aquila-cms/client/` | `@aquila/cms-client`, a TypeScript library a site's own Vue front end uses to read the public API | An npm package, so it is not in the jar. It is not on npm yet: a site links it from a checkout of this repository ([guide](docs/using-aquila-cms.md), section 2) |

```
your site ──Maven──> aquila-cms (Java + admin app) ──> aquila-core
your site's front end ──linked from a checkout──> @aquila/cms-client
a module (aquila-page, ...) ──Maven──> aquila-cms
```

## Building

- `mvn -q clean install` from this folder builds and tests everything and installs it into `~/.m2`, where the modules
  and the demo site take it from. No Node is needed: the build downloads its own.
- The PostgreSQL tests need Docker and are skipped without it.

## Using it

`docs/using-aquila-cms.md` is the guide: installing it in a site, defining content types, the API, and writing a module.
