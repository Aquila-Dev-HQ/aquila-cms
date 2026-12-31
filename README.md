# Aquila CMS (the platform)

Aquila CMS is a headless content management system (it serves content through a JSON API) that a Java website, built
with Spring Boot, adds as one dependency. This repository is the platform: the CMS itself, and the base that Aquila
modules build on.

The other repositories:

- [`aquila-page`](https://github.com/Aquila-Dev-HQ/aquila-page): the pages module.
- [`aquila-design`](https://github.com/Aquila-Dev-HQ/aquila-design): the design system module.
- [`aquila-components`](https://github.com/Aquila-Dev-HQ/aquila-components): the components module, ready-made blocks for pages.
- [`aquila-cli`](https://github.com/Aquila-Dev-HQ/aquila-cli): the `aquila` command-line tool, which creates and runs sites.
- [`aquila-demo`](https://github.com/Aquila-Dev-HQ/aquila-demo): a complete site using the platform and the pages module.
- [`aquila-cms-docs`](https://github.com/Aquila-Dev-HQ/aquila-cms-docs): the source of the documentation site.

Licence: Apache License 2.0 (see [`LICENSE`](LICENSE)).

**The documentation is at <https://docs.aquila-cms.dev>:** installing, a first site step by step, content types, the
API, pages, and writing a module.

**Release 0.1.0 is on Maven Central.** A site adds one dependency, `dev.aquila-cms:aquila-cms:0.1.0`
(see [Installation](https://docs.aquila-cms.dev/start/installation)), or you let the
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
| `aquila-cms/client/` | `@aquila-cms/client`, a TypeScript library a site's own Vue front end uses to read the public API | An npm package, so it is not in the jar. A site installs it with `npm install @aquila-cms/client` ([Showing content](https://docs.aquila-cms.dev/basics/showing-content)) |

```
your site ──Maven──> aquila-cms (Java + admin app) ──> aquila-core
your site's front end ──npm──> @aquila-cms/client
a module (aquila-page, ...) ──Maven──> aquila-cms
```

## Building

- `mvn -q clean install` from this folder builds and tests everything and installs it into `~/.m2`, where the modules
  and the demo site take it from. No Node is needed: the build downloads its own.
- The PostgreSQL tests need Docker and are skipped without it.

## Working on the admin app

The admin screen lives in `aquila-cms/admin` (Vue 3, Vite, Nuxt UI), beside the CMS's Java code in `aquila-cms/src`. Maven builds it into the `aquila-cms` jar, and the CMS serves it at `/cms/admin/` (any path under it without a file extension returns `index.html`, so Vue Router deep links work). You do not need Node installed: the Maven build downloads its own copy into `aquila-cms/target`.

Build and test everything from the repository root with `mvn install`. To run the CMS's tests on their own, use `mvn -pl aquila-cms -am verify`. After one full build, `-DskipFrontend` leaves the admin app and the client alone, for a quick Java-only run (for example `mvn -pl aquila-cms verify -DskipFrontend`); don't combine it with `clean`, which deletes the built admin app.

For day-to-day front end work, use the Vite dev server (hot reload) in front of a running example site:

1. Start the example site, which listens on port 8080: `mvn -pl example-site spring-boot:run`.
2. In another terminal, `cd aquila-cms/admin`, run `npm ci` once, then `npm run dev`.
3. Open <http://localhost:5173/cms/admin/>. Vite proxies `/cms/api` and `/cms/media` to `http://localhost:8080`, so <http://localhost:5173/cms/api/admin/config> returns the site's name (and its modules' `plugins`). The login cookie works because the browser only talks to port 5173. Modules' [screens](https://docs.aquila-cms.dev/modules/admin-plugins) are missing there, because Vite does not proxy `/cms/admin/plugins`; look at those on port 8080.

Other scripts: `npm run build` (type-check plus production build into `target/classes/META-INF/resources/cms/admin`), `npm test` (Vitest).

## Working on the example site's front end

The example site's Vue front end lives in `example-site/frontend` (a blog list at `/` and a post at `/posts/:slug`).
Maven builds it into the example site's jar, and Spring Boot serves it at `/`. Maven builds `aquila-cms` (and with it the client in `aquila-cms/client`) before
`example-site` (module order), so `mvn -pl example-site ...` on its own needs the client's `dist/` to exist already: run
`mvn install` from the root once.

For hot reload:

1. Start the example site: `mvn -pl example-site spring-boot:run` (port 8080 by default).
2. In another terminal, `cd example-site/frontend`, run `npm ci` once, then `npm run dev`. If the site runs on another
   port, say 8081, use `BACKEND_PORT=8081 npm run dev`.
3. Open <http://localhost:5173/>. Vite proxies `/cms` and `/api` to the example site.

After changing the client package, run `npm run build` in `aquila-cms/client` (or `mvn install`) so the site sees the new
`dist/`.

The blog's classes (`BlogPost`, `Author` with its list of `AuthorLink` records, `BlogPostSeo`, `Category`) are example code in
`example-site/src/main/java/dev/aquilacms/example/blog/`, with their tables in `db/migration/V2__blog.sql` and
`V3__author_links.sql`, and label overrides in `messages.properties`. They are throwaway: delete them when a real blog
module exists. A fresh site shows "No posts on this page." Sign in at `/cms/admin/`, open Blog posts, and create and
publish some posts (each can have an author, a cover image, tags and an SEO description).
