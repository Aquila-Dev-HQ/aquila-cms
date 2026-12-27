# Using Aquila CMS in your Spring Boot site

Aquila CMS is a Spring Boot starter (`aquila-cms`). Add it to a host site and the site gets a headless CMS over
HTTP under `/cms/**`: content types that you write as JPA entities in your own code, an admin screen and JSON API with
login to edit their items, a media library, and a public read API. `example-site/` in this repo is a complete host that
you can copy from. Modules add to it, each in a repository of its own: `aquila-page` adds pages with their own URLs,
drawn from templates you write (section 14 points to it); section 15 is for writing a module yourself.

If you are new to Spring Boot: section 10 says in a few words what the main Spring terms in this guide mean here.

## 1. Install the dependency

The module is not on Maven Central yet. Install it into your local Maven repository, then depend on it:

```bash
cd aquila-cms
mvn install            # add -DskipTests to go faster
```

```xml
<dependency>
  <groupId>dev.aquila-cms</groupId>
  <artifactId>aquila-cms</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

The host also needs a JDBC driver (H2 or PostgreSQL). Adding the dependency is all the wiring there is: Spring Boot
finds the module's auto-configuration by itself (see section 10). No `@ComponentScan`, no `@Import`.
The dependency also brings `aquila-core`, the small framework module that holds `Model`, `@Extends` and
`@DefaultEntity` (section 3); you never declare it.

## 2. Showing content in your Vue app

If the site has a Vue front end, the `@aquila/cms-client` package fetches the public API for you (typed functions plus
the `useEntries` and `useEntry` composables). It is not on npm yet, so keep a checkout of this repository beside
your site, run `mvn install` in it, and link the package in your site's `package.json`:

```json
"@aquila/cms-client": "file:../aquila-cms/aquila-cms/client"
```

```ts
import { useRoute } from 'vue-router'
import { useEntries, useEntry } from '@aquila/cms-client'

interface Post { title: string | null; summary: string | null }
const { data: posts, total, loading, error } = useEntries<Post>('blog-post', { limit: 10, sort: '-publishedAt' })
const route = useRoute()
const { data: post } = useEntry<Post>('blog-post', () => route.params.slug as string)
```

It works with no setup (same origin, `/cms/api`). A linked install needs one copy of Vue: add
both `resolve: { dedupe: ['vue'] }` in `vite.config.ts` and a `paths` entry `"vue": ["./node_modules/vue"]` in the
tsconfig `compilerOptions`. Every field may be `null`, so handle that in templates. See
`aquila-cms/client/README.md` for configuration (`configureCms`), media and rich text, errors and filters.

## 3. Defining your types

A content type is an ordinary JPA entity in your site's own code. You write the class, you write the SQL migration for
its table, and a few annotations tell the CMS what to show. There is no type builder in the admin: a new field means a
code change and a migration. In exchange the data is typed Java, your own code can query it with plain Spring Data, and
the table is yours.

`@Entity` is JPA's annotation for a class that is mapped to a table: each object is a row, each field a column. JPA is
Java's standard for this, and Hibernate is the library that does the work. `@CmsType` puts the entity in the CMS, and
`@CmsField` does the same for one field: **a field without `@CmsField` is invisible to the CMS** (no form input, no
column, never in the public API). Validation is plain Bean Validation, Java's standard annotations for rules on a field
(`@NotBlank`, `@Size`...).

### 3.1 A first type

The `example-site` has a complete, throwaway blog in `example-site/src/main/java/dev/aquilacms/example/blog/` with its
migration `example-site/src/main/resources/db/migration/V2__blog.sql`. Here is the heart of it:

```java
@Entity
@Table(name = "blog_post")
@CmsType(apiId = "blog-post")                      // name and plural come from the messages file, see 3.8
public class BlogPost extends Model implements Publishable, SoftDeletable {

    @CmsField(title = true, listed = true, searchable = true)
    @NotBlank @Size(max = 200)
    private String title;

    @CmsField(type = CmsFieldType.LONG_TEXT)
    @Size(max = 500)
    private String summary;

    @CmsField(type = CmsFieldType.RICH_TEXT)
    @Lob
    private String body;

    @CmsField(listed = true, filterable = true)
    @Enumerated(EnumType.STRING)
    private Category category;

    @CmsField(listed = true)
    @ManyToOne(fetch = FetchType.LAZY)
    private Author author;                          // another @CmsType: a searchable dropdown

    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private MediaAsset cover;                       // a media-library file

    @CmsField
    @ElementCollection
    @CollectionTable(name = "blog_post_tags")
    @OrderColumn(name = "position")
    private List<String> tags = new ArrayList<>();

    @Embedded private Publication publication = new Publication();
    @Embedded private SoftDeletion softDeletion = new SoftDeletion();

    // public getters and setters for every field (the CMS reads and writes through them)
}
```

The rules in short:

- Extend `dev.aquilacms.core.Model` (3.4) and put `@Entity` and `@CmsType` on the class.
- Exactly one field has `@CmsField(title = true)`, and it is a `String`. It names the item in lists, link pickers and
  "can't delete" messages.
- Every `@CmsField` needs a **public getter and a public setter**. The CMS reads and writes through them (Spring's
  `BeanWrapper`, which gets and sets a property by its name), not through the private field, and startup fails without
  them.
- Capabilities (`Publishable`, `SoftDeletable`) are interfaces you implement plus an embedded object that holds the
  columns (3.4). Add either, both or neither.
- Write the table yourself in a migration (3.5). Hibernate does not create it.
- An entity without `@CmsType` (like the example's `Note`) is an ordinary host entity. The CMS ignores it.
- A concrete `@CmsType` class that is **not** an `@Entity` is ignored too (only entities can be content types), but
  startup logs a warning for it, because the usual cause is a forgotten `@Entity` (3.11).

The CMS finds your types by itself: after Hibernate has built its list of mapped entities, it takes every one carrying
`@CmsType`. Nothing to register, no `@ComponentScan`.

### 3.2 `@CmsType` (on the class)

| Attribute | Default | Meaning |
|---|---|---|
| `apiId` | required | The id used in URLs, for example `blog-post` in `/cms/api/content/blog-post`. Lower-case words joined by single hyphens; unique across types. Keep it stable: pending edits are stored under it. |
| `publicApi` | `false` | Serve this type from the public read API. A `Publishable` type is public regardless. Any other type answers 404 publicly unless you set this. |
| `name` | none | Singular display name, used only when the messages file has none (3.8). |
| `plural` | none | Plural display name, same fallback rule. |
| `defaultSort` | none | The sort of lists when the request gives none, in the `sort` syntax of 3.7 (for example `-publishedAt` or `title`). Without it: newest published first in the public API for a `Publishable` type, otherwise most recently updated first. Checked at startup with the same rules as a request's `sort` (3.7): a key that cannot be sorted on stops startup with an error naming the type and the key. Public lists skip a key naming a field the public API does not show (3.7). |

`@CmsType` is `@Inherited`, so a module can put it on a base class (3.9).

### 3.3 `@CmsField` (on a field)

| Attribute | Default | Meaning |
|---|---|---|
| `label` | none | Form label, used only when the messages file has none (3.8). |
| `help` | none | Help text, same fallback rule. |
| `title` | `false` | Marks the title field. Exactly one per type; it must be a `String` and be on the entity itself, not on an extension. |
| `listed` | `false` | Show as a column in the admin list. (The title, the status and the updated date are always shown.) |
| `searchable` | `false` | Include in the admin list's search box. Only for `String` fields. The title is always searched. |
| `filterable` | `false` | Add a dropdown for it to the admin list (enum, `options`, boolean and link fields only). **It only adds that dropdown**: the API can already filter on any simple, tags or link field (3.7). |
| `order` | declaration order | Position in the form and list; lower first. Fields of a `@MappedSuperclass` come before the subclass's. |
| `type` | inferred | Chooses the flavour of a `String`: `TEXT`, `LONG_TEXT` or `RICH_TEXT`. Valid on `String` fields only. |
| `options` | none | Makes a `String` field a dropdown whose choices come from a bean of yours (15.4). Not together with `type`. |

**Reserved names.** A `@CmsField`, on the entity or on an extension, must not be called `q`, `status`, `sort`, `offset`
or `limit`. Its Java name is its key in `data` and in list queries, and those five are the list queries' own parameters
(3.7), so such a field could never be filtered on. It fails startup; rename the Java field (a `status` field could be
`state` or `stage`, say). Inside a record these names are free, and names starting with `_` are reserved instead (3.12).

### 3.4 Field types, validation and the capability columns

The field type comes from the Java type and its JPA mapping. Only a `String` needs `type`.

| Java / JPA | CMS type | Admin editor | `data` value in the API |
|---|---|---|---|
| `String` | `text` (default), `longText`, `richText` | input, textarea, rich text editor | string |
| `Integer`, `Long`, `int`, `long` | `number` (whole) | number input | number |
| `BigDecimal`, `Double`, `double` | `number` (decimal) | number input | number |
| `Boolean`, `boolean` | `boolean` | checkbox | boolean |
| `LocalDate` | `date` | date picker | `"2026-12-23"` |
| `Instant` | `dateTime` | date and time picker | ISO-8601 UTC string |
| any `enum` | `select` | dropdown of the constants | the constant's name, `"NEWS"` |
| `String` with `@CmsField(options = X.class)` | `select` | dropdown of the choices that the bean X lists (15.4) | the chosen value, `"content-page"` |
| `List<String>` with `@ElementCollection` | `tags` | tags input | array of strings |
| `MediaAsset` with `@ManyToOne` | `media` | image picker | `{id, url, altText, width, height, mimeType}` |
| `List<MediaAsset>` with `@ManyToMany` and `@OrderColumn` | `mediaList` | ordered gallery picker | array of the above |
| another `@CmsType` entity with `@ManyToOne` | `link` | searchable dropdown | `{id, title, slug}` or `null` |
| `List<` another `@CmsType` entity `>` with `@ManyToMany` | `links` | searchable multi-select | array of the above |
| `List<X>` with `@CmsRecords`, X a record class or a `@CmsRecordBase` | `repeater` (3.12) | a card with a form per record | array of `{_type, _id, ...the record's fields}` |

Details that matter:

- **Associations must be the owning side.** A `@CmsField` association is `@ManyToOne` or `@ManyToMany`. `@OneToOne` and
  `@OneToMany` are refused at startup, because they can be the inverse side, where setting the field writes nothing and
  the edit would be lost silently.
- **A `List<MediaAsset>` needs `@OrderColumn`**, otherwise Hibernate maps an unordered "bag" and the gallery order is
  lost on reload. Do the same for `links` if the order matters.
- **`link` / `links`** target any other `@CmsType`. The field may also be typed with a replaceable base (`AbstractPage
  parent`, `List<AbstractPage> items`): at startup Aquila points it at whichever class is live, the module's default or
  the site's replacement (3.10). `slug` in the value is set only when the target is `Publishable`. In the **public** API
  a link to an item that is not published or is in the trash comes out as `null`, and a `links` list drops it, so
  nothing hidden leaks. A `link` or `links` field whose target type the public API does not serve (neither `Publishable`
  nor `publicApi = true`, 3.2) is **left out of the public API altogether**: it is not in an item's `data`, not in the
  type's schema (`/cms/api/types/{apiId}`), and filtering or sorting on it is a 400 exactly as for a field that does not
  exist. The admin sees all of them.
- **Enums: use `@Enumerated(EnumType.STRING)`.** JPA's default is `ORDINAL`, which stores the constant's position, so
  reordering or inserting a constant silently re-labels every stored row. `STRING` stores `NEWS`. Option labels come from
  the messages file (`Category.NEWS=News`), else the readable constant name.
- **Rich text** is cleaned by the server on every save (allowed tags and rules in section 9, "Rich text").
- **Validation is Bean Validation, read from the field.** `@NotNull`, `@NotBlank` and `@NotEmpty` mark the field
  required in the form. `@Size(max)` sets the input's maximum length. `@Min`, `@Max`, `@DecimalMin` and `@DecimalMax`
  bound numbers. Every other constraint (`@Pattern`, `@Email`, your own) is not shown in the form but is enforced. The CMS
  runs the Jakarta `Validator` on each save and on publish, and returns the violations as the `errors` map keyed by field
  name. Required is checked on every save; validation groups are not used.
- **Text length limits.** A string's maximum length is `@Size(max)` if there is one, else `@Column(length)`, else 255 (the
  JPA default for a `varchar` column). A field whose column type you spell out yourself has **no limit unless it has
  `@Size`**: `@Lob`, `@Column(columnDefinition = "text")`, or Hibernate's `@JdbcTypeCode(...)` (for example
  `@JdbcTypeCode(SqlTypes.LONG32VARCHAR)`), because `length` says nothing about such a column. A longer value is a field
  error, "must be at most N characters", instead of a failed `INSERT`. So **a `LONG_TEXT` or `RICH_TEXT` field on a plain `String` with no
  `@Column(length)` is capped at 255 characters**: give it a bigger column (`@Column(length = 20000)` and a matching
  `varchar(20000)`) or use `@Lob`.
- **`@Lob String` and portability.** `@Lob` is the easy way to say "big text", but the column type it needs differs per
  database: H2 uses `clob`, while Hibernate expects `oid` for a `@Lob String` on PostgreSQL, so **one migration cannot
  serve both**. If the site must run on both, take the portable choice: a large `varchar` with a matching
  `@Column(length = ...)` (as the CMS's own test entities do), or keep `@Lob` and write one migration per vendor. The
  `example-site` runs on H2 only, so its `body` keeps `@Lob` and `clob`.
- **Numbers.** A whole-number field (`Integer`, `Long`) rejects a decimal value ("must be a whole number"); the bounds come from `@Min` / `@Max` or `@DecimalMin` / `@DecimalMax`.
- **Unsupported types fail startup** (a `Map`, a `LocalDateTime`, a custom class...). Wrap or convert them in your own code.
  A `List` of a small class of your own can be a list of records (3.12).
- **Your own converter.** A bean of yours that implements `FieldConverter` replaces the CMS's converter for the field
  types it names; two such beans for one type stop startup. Two of its methods have a default that is usually right:
  `check` tests a value the item already holds before a publish or unpublish (by default only before a
  publish, that it is still one of the field's `options`), and `toDraft` gives the shape that a pending edit stores (by
  default that of `toRequest`).

**What each building block adds to the table.** The columns come from the class you extend and the capabilities you
implement. Column names are fixed by the framework classes, so you cannot rename them:

| You write | Columns your table needs | Behaviour it switches on |
|---|---|---|
| `extends Model` (always) | `id bigint` primary key, auto-generated; `created_at` and `updated_at`, both `not null` | `created_at` and `updated_at` are filled by Hibernate before insert and update. |
| `implements Publishable` plus `@Embedded private Publication publication = new Publication();` | `slug varchar(100)` (nullable), `status varchar(16) not null` (`DRAFT` or `PUBLISHED`), `published_at` | Draft and published states, a slug, publish / unpublish, pending edits of published items, the public API shows published items only. |
| `implements SoftDeletable` plus `@Embedded private SoftDeletion softDeletion = new SoftDeletion();` | `deleted_at` (nullable) | Delete moves the item to the trash; restore; a Trashed filter. |

The embedded fields **must be named exactly `publication` and `softDeletion`** (checked at startup): the CMS's queries and
`notTrashed()` use those attribute names. Use the `@Embedded` object with the getter the interface asks for (`getPublication()`,
`getSoftDeletion()`).

`Model` and the two capabilities are the pattern for anything a future module wants to add: an interface the CMS tests
with `instanceof`, plus an `@Embeddable` that adds columns (Java has one superclass, and an interface cannot hold
fields). An `@Embeddable` is a value object: no table of its own, its fields become columns of the owning entity's table.

**A `@CmsField` can also be on a `@MappedSuperclass`** between `Model` and your entity, so several types can share a
group of fields.

### 3.5 Your migrations

You write the table in a Flyway migration in your own `src/main/resources/db/migration`: an SQL file with a version in its
name (`V2__blog.sql`), which Flyway runs once, at startup, on each database that has not had it yet. With
`ddl-auto: validate` (section 7) Hibernate then checks that entity and table agree and names what differs.
From the example (`V2__blog.sql`, shortened):

```sql
create table author (
    id bigint generated by default as identity primary key,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    name varchar(255),
    bio varchar(255),
    photo_id bigint,                       -- a media field: a plain column, no foreign key
    deleted_at timestamp(6) with time zone -- SoftDeletion
);

create table blog_post (
    id bigint generated by default as identity primary key,
    created_at timestamp(6) with time zone not null,   -- Model
    updated_at timestamp(6) with time zone not null,
    title varchar(200),
    summary varchar(500),
    body clob,                             -- @Lob; H2 only, see 3.4
    category varchar(255),                 -- enum stored by name
    author_id bigint references author (id),   -- another of the site's own tables: a foreign key is fine
    cover_id bigint,                       -- media: no foreign key
    slug varchar(100),                     -- Publication
    status varchar(16) not null,
    published_at timestamp(6) with time zone,
    deleted_at timestamp(6) with time zone,                -- SoftDeletion
    constraint uq_blog_post_slug unique (slug)
);

create table blog_post_tags (              -- the @ElementCollection
    blog_post_id bigint not null references blog_post (id),
    tags varchar(255),
    position int not null,                 -- the @OrderColumn
    primary key (blog_post_id, position)
);
```

The same SQL runs on H2 and PostgreSQL (identity columns, `timestamp(6) with time zone`), so the example needs no
per-vendor folders.

**Foreign keys only to your own tables.** Your migration may reference your own tables (`author_id ... references
author`), never the CMS's (`cms_media_asset`). The CMS runs its Flyway **after** yours (section 7), so on a fresh database
`cms_media_asset` does not exist yet when your migration runs. So media columns (`cover_id`, `photo_id`, the `media_id`
of a gallery's join table) are plain `bigint`s with no constraint. The CMS enforces "in use" itself: it finds every media
field through JPA's metamodel, and refuses to delete a file that anything refers to.

**Slugs: add a unique constraint.** The CMS checks that a slug is unused (among every row of the type, trashed ones
included, so restoring never creates a clash), but two saves at the same instant can both pass that check. Add
`unique (slug)` to the table, as the example does, so the database has the last word.

**Extension tables** (3.9) and the join tables of `links` fields follow the same rules; the join table's name and column
names are Hibernate's defaults unless you set `@JoinTable`.

### 3.6 Drafts, trash and deleting

- **Publishable types.** A *draft* item (never published, or unpublished) is edited directly on its row. Saving a
  **published** item never changes the live row: the edit is validated exactly like a direct save, then stored as the
  item's **pending revision** (table `cms_revision`, at most one per item, as JSON), and the editor shows "changes
  pending". **Publish** applies it and validates again; **Discard** drops it; **Unpublish** applies it first, then goes
  back to draft. The public API never reads revisions. A revision can outlive a code change: on publish a key that is
  no longer a field is dropped silently, a field added since the edit was saved keeps its live value, and a value that
  no longer fits its field is a 400 on that field.
- **The trash (`SoftDeletable`).** *Delete* moves the item to the trash. It keeps its status (a restored published
  item is public again), its slug stays taken, and it is never blocked. *Delete permanently* is available only from
  the trash.
- **Trash and restore don't validate.** They write `deleted_at` and `updated_at` with a direct `UPDATE` instead of
  changing the loaded entity. So they never look at the item's content (a broken legacy row can still be trashed), and
  **the entity's own `@PreUpdate` callbacks do not run** for them.
- **Permanent delete is blocked while anything refers to the item**, with the reason: "Can't delete Hello world: 3
  comments and 1 menu item refer to it." The CMS finds the references through JPA's metamodel: every attribute of any
  entity of the site that is a `@ManyToOne`, `@OneToOne`, `@ManyToMany` or element collection pointing at this class
  (the inverse, `mappedBy` side of a `@OneToOne` holds no key and does not count; see the next point), plus links
  named in another item's pending revision ("1 pending edit") and links inside a list of records (3.12), which the CMS
  notes itself at each save. A reference held by an extension counts as its item's
  ("1 blog post"). A reference that your own mapping already removes (`cascade = REMOVE`, `orphanRemoval`,
  `@OnDelete`) does not block, nor does the CMS's own note (of rich text, a pending edit or a list of records) of an
  item that no longer exists (deleted through your own repository, say). A database foreign-key error the scan could
  not see is turned into a 409 "still in use". A type without `SoftDeletable` is deleted for good at once, under the
  same rule.
- **Two-way one-to-ones are tidied in memory.** When another entity holds the inverse side (`@OneToOne(mappedBy = ...)`)
  of a one-to-one whose key is on the deleted item's row, and that entity is loaded (an `EAGER` one-to-one, JPA's
  default, loads it together with the item), the CMS sets its inverse field to `null` before deleting. JPA expects your
  code to keep both sides of a two-way relation in step, and Hibernate refuses to flush a loaded entity that still
  points at a deleted one. Only the in-memory copy changes: the inverse side has no column, so nothing is written for
  it, the other row stays, and nothing else is deleted. Finding those entities costs one `SELECT` per such relation.
- **Extension rows (3.9) are part of the item**: they are deleted with it and never block.
- **The soft-deletion embeddable can be `null`.** Hibernate loads an embedded object whose columns are all `NULL` as
  `null`, whatever the field initialiser says, so on a live row `getSoftDeletion()` can be `null`. Always ask
  **`isTrashed()`**, which handles it.
- **The CMS never filters your own queries.** Your repositories see trashed rows unless you exclude them. Use the
  ready-made `Specification` (Spring Data's reusable WHERE clause) or a derived query (one that Spring Data builds from
  the method's name):

```java
public interface BlogPostRepository extends JpaRepository<BlogPost, Long>, JpaSpecificationExecutor<BlogPost> {
    List<BlogPost> findBySoftDeletionDeletedAtIsNull();      // derived query: softDeletion.deletedAt is null
}

repository.findAll(SoftDeletable.notTrashed());              // the same filter as a Specification
```

  (`findBy` + the embedded attribute `SoftDeletion` + its column `DeletedAt` + `IsNull`. This is why the field must be
  called `softDeletion`.) To list only live, published items yourself, add
  `publication.status = PUBLISHED`.

### 3.7 Listing, filtering and sorting through the API

The admin list and the public list share one query builder that runs in the database.

- **Page size.** `limit` defaults to **20** in the public API and **25** in the admin list, and both are capped at
  **100** (a larger value is quietly lowered). `limit` below 1 or `offset` below 0 is a 400.
- **Filters.** Any other query parameter filters on the field of that name, by equality: `?category=NEWS`,
  `?featured=true`, `?author=3` (a link filters by the target's id), `?tags=news` (the item has that tag). A filter
  works on **any simple, tags or link field** (text, long text, number, boolean, date, date-time, enum, link and tags);
  `@CmsField(filterable = true)` only adds the admin dropdown. Rich text, media, `links` and `repeater` fields cannot be filtered,
  and in the public API neither can a link to a type the public API does not serve (3.4: it is not a public field). The
  parameters with a meaning of their own are `limit`, `offset`, `sort` in the public API and `q`, `status`, `sort`,
  `offset`, `limit` in the admin list; no field may have one of those names (3.3).
- **Sorting.** `?sort=title` or `?sort=-title` for descending; several keys may be comma-separated. Sortable keys are the
  type's simple fields (text, long text, number, boolean, date, date-time, enum), **link fields** (sorted by the target's
  title), the fields of its extensions, and `createdAt`, `updatedAt` and, for a `Publishable` type, `slug` and
  `publishedAt`. Rich text, media, tags, `links` and `repeater` fields cannot be sorted on, and a public request cannot sort on a link to
  a type the public API does not serve (3.4). `@CmsType(defaultSort)` must be one of these keys (3.2). Admin lists use
  the whole default; **public lists leave out a default key that names a field the public API does not show** (such a
  link), so the public order reveals nothing about it, and use the remaining keys, or the usual order (newest published
  first for a `Publishable` type, else most recently updated) when none is left. Startup logs a WARN naming the type and
  the key. Ties are broken by id, newest first, so paging never repeats a row.
- **Lazy relations on list pages.** `link`, `links`, `tags`, `media` and `mediaList` fields are lazy relations: Hibernate
  loads each one when the response reads it, so a page of 25 items with an author link costs one query for the page and
  then one more per row (the "N+1" problem). Set
  `spring.jpa.properties.hibernate.default_batch_fetch_size: 50` in your `application.yml` and Hibernate loads a
  relation for up to 50 rows in one `IN (...)` query instead. It applies to your own queries too, and changes no
  results.
- **NULL ordering.** Where a value is `NULL`, H2 sorts it first when ascending and PostgreSQL last, so the order of items
  with an empty value differs between the two databases.
- **Bad values are a 400**, never a 500: `?count=abc` on a number field, `?publishedAt=x`, an unknown filter key, a sort
  on a rich text field. The body has an `errors` entry for the key.

### 3.8 Labels: the messages file

Every label (type names, field labels, help, enum options, the extension section headings) is looked up through Spring's
`MessageSource`, which Boot backs with your `src/main/resources/messages.properties`: one text per line, found by its key.
The example's file:

```properties
BlogPost=Blog post
BlogPost.plural=Blog posts
BlogPost.title.help=Shown on the blog list
Category.NEWS=News
Category.DEV=Development
```

Keys use the entity's **simple class name**. For each label the first hit wins:

| Label | 1. messages key | 2. annotation | 3. last resort |
|---|---|---|---|
| Type name | `BlogPost` | `@CmsType(name)` | readable class name: "Blog post" |
| Type plural | `BlogPost.plural` | `@CmsType(plural)` | the name plus "s": "Blog posts" |
| Type description (public schema) | `BlogPost.description` | none | `null` |
| Field label | `BlogPost.title` | `@CmsField(label)` | the field name made readable: `publishedAt` is "Published at" |
| Field help | `BlogPost.title.help` | `@CmsField(help)` | none |
| Enum option | `Category.NEWS` | none | readable constant: "News" |
| Extension section heading | `BlogPostSeo` | none | readable class name |
| Record class (3.12) | `AuthorLink` | none | readable class name, without its base's `suffix`: "Author link" |
| Slug, status, published date, trashed date | `Publication.slug`, `Publication.status`, `Publication.publishedAt`, `SoftDeletion.deletedAt` | none | "Slug", "Status", "Published at", "Trashed at" |

- An **extension's field** is keyed by the extension class that declares it (`BlogPostSeo.metaDescription`), not by the
  entity it extends. A **record's field** is keyed by the record class (`AuthorLink.url`).
- The lookup uses the request's locale (add `messages_fr.properties` and so on); the plain `messages.properties` is the fallback.
- **The CMS ships no `messages.properties`**: Java loads the first file of a given name on the classpath, so a shipped
  one would hide yours or be hidden by it. A module that wants default wording ships a file with its own name and tells
  sites to add it to `spring.messages.basename` after theirs, so the site's keys win.
- A missing key never errors. **Except** with `spring.messages.use-code-as-default-message=true`: then Spring returns
  the key itself for a missing one, which counts as a hit and beats the `@CmsField(label)` and readable-name fallbacks,
  so the admin would show "BlogPost.title". Leave that property off (its default) if you rely on those fallbacks, or
  give every key.

### 3.9 Extending a type (`@Extends`)

Fields can be added to an entity without changing its class, which is how a site adds columns to a module's entity.
Write a small entity that **shares the target's id**:

```java
@Entity
@Table(name = "blog_post_seo")
@Extends(BlogPost.class)
public class BlogPostSeo extends Model {

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private BlogPost target;                       // same id as the post

    @CmsField @Size(max = 160)
    private String metaDescription;
    // getters and setters
}
```

```sql
create table blog_post_seo (
    id bigint primary key references blog_post (id),   -- the post's id is this row's id
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    meta_description varchar(160)
);
```

Each post has at most one such row, and the row's primary key is the post's own id.

- **`@OneToOne @MapsId` needs `@JoinColumn(name = "id")`.** `@MapsId` says "my primary key is the target's key". `Model`'s
  own column is called `id`, and under `@MapsId` the key and the association are the same column. Without the
  `@JoinColumn`, Hibernate invents the name `<owner>_id` (`blog_post_id`) for the shared column, and `ddl-auto: validate`
  then fails because your table has `id`.
- **Rules (checked at startup).** The extension extends `Model`; its target is an entity (or the base of a
  `@DefaultEntity`, 3.10) and is not itself an extension; it has **exactly one** `@OneToOne @MapsId` field pointing at the
  target, declared on the extension or inherited from a `@MappedSuperclass`; it never carries `@CmsType`; and it declares
  no title field.
- **Several extensions** of one target are allowed, in `@Extends(order = ...)` order, then class name.
- **In the CMS**, the extension's `@CmsField`s form a section after the target's own in the edit form (headed by the
  extension's label), and appear merged into the item's `data` and the public type schema as if they were the target's
  own. They may be `listed`, `searchable` and `filterable`, and sorted on. Because they share one `data` object, **field
  names must not clash** with the target's or with another extension's: a clash fails startup.
- **A missing row reads as "all fields empty"**; the row is created by the first save that sets a value. Saving writes the
  target and its extensions in one transaction, and a pending revision holds the extension values too.
- **Your own code** reads one directly through the registry: `entityRegistry.extensionOf(post, BlogPostSeo.class)`
  returns an `Optional` (call it inside a transaction).
- **Foreign key:** the extension table may reference the target's table only when it is your own table (the rule of 3.5).

**Extending a replaceable entity (3.10).** Name the base in both places, `@Extends` and the link field. This is the
recommended form, and the only one a module can ship, because a module cannot know which class a site will make live:

```java
// shipped by a module, knowing only the base
@Entity
@Table(name = "page_seo")
@Extends(AbstractPage.class)
public class PageSeo extends Model {

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private AbstractPage target;                   // DefaultPage, or the site's Page: decided at startup

    @CmsField @Size(max = 160)
    private String metaDescription;
    // getters and setters
}
```

```sql
create table page_seo (
    id bigint primary key,                         -- the page's id; no foreign key, see below
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    meta_description varchar(160)
);
```

- **It survives a switch.** The class needs no edit when a site replaces the default, or stops replacing it: at the next
  startup the link points at the other class. The *rows* are another matter (3.10, "Switching later").
- **No foreign key in the module's migration.** The migration is written before anyone knows which page table a site
  uses. A key to `aquila_page` would reject every row once a site replaces the default.
- **Two other forms work too**, and suit a site that knows its own class: a field typed with the concrete live class
  (`private Page target`), or typed with the base and carrying `@OneToOne(targetEntity = Page.class)`. Both name one
  class, so they have to be edited after a switch, or startup fails. When there is a `targetEntity`, it is what counts as
  the link's type, as in JPA: one that names an unrelated entity is refused even if the field's Java type fits.

### 3.10 Replacing an entity (`@DefaultEntity`)

This is for **module authors** and for sites that adopt a module. A module ships a ready-to-use entity; a site that
wants its own columns replaces it instead of forking the module.

```java
// in the module
@MappedSuperclass @CmsType(apiId = "page")             // @CmsType is @Inherited
public abstract class AbstractPage extends Model implements Publishable { /* annotated fields */ }

@Entity(name = "AquilaPage") @Table(name = "aquila_page")
@DefaultEntity                                         // "use me unless the site replaces me"
public class DefaultPage extends AbstractPage {}

// in a site that wants its own
@Entity @Table(name = "page")
public class Page extends AbstractPage { @CmsField private String heroColour; }
```

- **The rule.** A `@DefaultEntity` is used unless **another concrete `@Entity` has the same direct superclass**, the base.
  The comparison is on the *direct* superclass only. If one exists, the default is left out of JPA entirely before
  Hibernate starts: Hibernate never sees it and `ddl-auto: validate` does not look for its table. The replacement
  becomes the active class, and the CMS keeps the base's `apiId`, so URLs, revisions and the public API carry on
  unchanged. If there is none, the default stays and the base is its own answer.
- **What does not count as a replacement.** A class that extends the default class itself (`class MyPage extends
  DefaultPage`) has `DefaultPage` as its direct superclass, not the base, so it is **not** a replacement: it is just
  another entity under a kept default (and Hibernate would then see an inheritance hierarchy you did not plan). Abstract
  classes, `@MappedSuperclass`es and another `@DefaultEntity` under the same base do not count either. Replace by
  extending the **base**.
- **For module authors: never name the default class.** Code in a module works with the base type, and asks the
  registry which class is live:

```java
Class<? extends Model> live = entityRegistry.activeClass(AbstractPage.class);   // DefaultPage, or the site's Page
Model page = live.getDeclaredConstructor().newInstance();                       // to create one
```

  `activeClass(base)` also works for an ordinary entity (it returns itself) and throws `IllegalArgumentException` for a
  class that is neither. `extensionsOf(...)` accepts the base too.
- **Extending a replaceable entity.** Name the base in `@Extends` and type the link field with it (3.9). Naming a
  replaced default in `@Extends` is a startup error.
- **Tables.** The default's migration still runs, so its table exists, empty, when the default is replaced.
- **A site that defines its own `ManagedClassNameFilter` bean** takes over from Aquila's filter (which is declared
  `@ConditionalOnMissingBean`; a subclass of `DefaultEntityFilter` counts as your own too). Your filter then
  decides which class is live: for each base, the **one** concrete entity directly under it that the filter lets
  through. That may be the default even though a replacement exists, or one of two replacements. If it keeps
  several, startup stops with an error that says so (3.11). It may keep none, to do without a module's entities
  altogether: the base then has no live class, and startup stops only if something you kept still points at it, by an
  association, an `@Extends`, or a field typed with one of the dropped entities. The error names that field or class.
  An entity that your own `PersistenceManagedTypes` bean leaves out counts as dropped in the same way (section 9,
  limit 20).

**Linking to a replaceable entity.** Any JPA association may be typed with the base, in a module or in a site:
`@ManyToOne`, `@OneToOne`, `@OneToMany` and `@ManyToMany`, on an entity or on a `@MappedSuperclass`, the base itself
included. (A `@CmsField` still has to be `@ManyToOne` or `@ManyToMany`, 3.4.)

```java
// in the module: a page's parent is "a page, whichever class that is"
@MappedSuperclass @CmsType(apiId = "page")
public abstract class AbstractPage extends Model implements Publishable {
    @CmsField @ManyToOne(fetch = FetchType.LAZY)
    private AbstractPage parent;
    // the other fields, getters and setters
}

@Entity @Table(name = "menu") @CmsType(apiId = "menu")
public class Menu extends Model {
    @CmsField(title = true) @NotBlank
    private String title;

    @CmsField @ManyToMany
    @JoinTable(name = "menu_items",
            joinColumns = @JoinColumn(name = "menu_id"),
            inverseJoinColumns = @JoinColumn(name = "page_id"))
    @OrderColumn(name = "position")
    private List<AbstractPage> items = new ArrayList<>();
    // getters and setters
}
```

```sql
create table menu_items (
    menu_id bigint not null references menu (id),  -- the module's own table: a foreign key is fine
    page_id bigint not null,                       -- a page of whichever class is live: no foreign key
    position int not null,
    primary key (menu_id, position)
);
```

- **Why it needs help.** An association becomes a foreign key and a join, so its target must have a table, and a
  `@MappedSuperclass` has none. Plain Hibernate refuses such a field. Aquila works out the live class before Hibernate
  starts and tells it the real target, so the result is what `targetEntity = Page.class` would give, decided at startup.
  It can't be decided any later, when the association is used, because JPA reads the target only once, while starting.
- **You write nothing extra**, and your other settings stay as they are: `fetch`, `cascade`, `mappedBy`, `@JoinColumn`,
  `@JoinTable`, `@OrderColumn` and so on. Lazy loading, JPQL joins and everything the CMS does with links and extensions
  work as for a concrete type.
- **No foreign key to a table you don't own.** A module's column, join table or extension table that points at a
  replaceable base gets no foreign key in the migration, for the reason given in 3.9. The CMS still blocks a permanent
  delete of an item that something links to (3.6), because it finds references through JPA's metamodel, not through
  database constraints.
- **Naming a concrete class still works** (`private Page parent`, or a `targetEntity`) and is left alone. Naming a default
  that has been replaced in `targetEntity` is a startup error. So is naming the base there: Hibernate keeps a
  `targetEntity` as written, so Aquila cannot point it at the live class. Type the field with the base and drop the
  `targetEntity`. What is not supported is in section 9, limit 20.
- **A base-typed field on a `@MappedSuperclass` outside your entity scan** (one from a shared library, say) is pointed at
  the live class too, for every entity of yours below it.

`aquila-page` ships such a page for real: its README has the columns a replacement's table needs, and extends it.

**Switching later.** The Java side follows by itself, but the rows do not. If a site switches between the default and its
own class *after* it has data, moving the rows is a migration the site writes, and it must cover **every table that holds
the pages' ids**, not only the page table:

- extension tables (`page_seo.id`), including those of modules;
- foreign key columns (`parent_id`);
- join tables (`menu_items.page_id`);
- columns with lists of records (3.12) that hold a `LinkRef` to a page, whose ids are inside the JSON;
- the CMS's own `cms_revision` and `cms_reference`, which record items by type and id (a pending edit's JSON holds the ids
  of linked items too).

Those rows keep the old ids. If the new table numbers its rows afresh, they point at whichever new page happens to have
the same number, and nothing reports it: Aquila does not check this at startup. The simple way out is to **copy the rows
with their ids** and then move the new table's identity counter past the highest one, so that every reference stays
right. It also keeps your migration away from the CMS's tables. Your Flyway runs before the CMS's (3.5), so on a fresh
database `cms_revision` and `cms_reference` do not exist yet, and a migration of yours that updates them would fail
there. A foreign key the site itself declared to the old table has to be dropped and pointed at the new one.

How it works, for the curious: Spring Boot scans the entity packages and builds the list of managed classes that
Hibernate gets, asking one `ManagedClassNameFilter` bean "keep this class?" for each. `aquila-core`'s
`DefaultEntityFilter` is that bean; to answer, it scans the same packages once itself. From that scan Aquila also lists
every association typed with a replaceable base, and hands the list to Hibernate as a setting. A small hook inside
Hibernate's startup turns it into an in-memory `orm.xml` (JPA's XML alternative to annotations) that names the real
targets, before Hibernate works out any table. `EntityRegistry` is built afterwards from what Hibernate actually mapped,
and checks that every such association really points at the live class. A site gets `aquila-core` through `aquila-cms`
without declaring it.

### 3.11 Startup errors

Every check fails startup before the first request, with an `AquilaStartupException` naming the class (and field). They
are Java mistakes caught early, like a compile error would be:

| Message (shortened) | Meaning and fix |
|---|---|
| `X is a @CmsType but does not extend dev.aquilacms.core.Model` | An entity with `@CmsType` must extend `Model`. (A `@CmsType` class that is not an `@Entity` is ignored, with the startup warning below.) |
| `X: apiId 'Y' must be lower-case words joined by single hyphens` | Use `blog-post`, not `BlogPost` or `blog_post`. |
| `Two content types share the apiId 'Y': A and B` | Make the `apiId`s unique. |
| `X needs exactly one @CmsField(title = true), found N` | Mark one field as the title. |
| `X.f: the title field must be a String` | Use a `String` field for the title. |
| `X.f: a @CmsField needs a public getter and setter` | Add both, public. |
| `X.f: the CMS cannot map a field of type T` | Use a type from the table in 3.4. |
| `X.f: a @CmsField association must be @ManyToOne or @ManyToMany, not @OneToOne or @OneToMany` | Use the owning side. |
| `X.f: a List<MediaAsset> needs @OrderColumn to keep its order` | Add `@OrderColumn`. |
| `X.f: an @ElementCollection field must be a List<String> (tags)` | Only lists of strings are tags. |
| `X.f: a collection field must be declared as List<X> with a concrete X` | Declare `List<Author>`, not `List` or `Collection<?>`. |
| `X.f: type = T is only valid on a String field` | `type` only picks between `TEXT`, `LONG_TEXT` and `RICH_TEXT`. |
| `X.f: searchable is only for String fields` | Remove it, or use a `String` field. |
| `X.f: filterable is only for enum, options, boolean and link fields` | Remove it; the API filters anyway (3.7). |
| `X.f: a field with options = P must be a String` | `options` is for a `String` field; for an enum the choices are its constants (15.4). |
| `X.f: options makes the field a select, so remove type = T` | Remove `type`. |
| `X.f: options names P, but there is no bean of that class; declare it with @Component or a @Bean method` | As it says. If P belongs to a module, the module may be switched off (`aquila.page.enabled=false` for `aquila-page`). |
| `X.f: options names P, but there are N beans of that class (a, b) and Spring can't choose between them; keep one, or mark one @Primary` | P is declared twice, often as a `@Component` and in a `@Bean` method as well. Remove one (15.4). |
| `X.f: links to Y, which is not a @CmsType` | Give the target `@CmsType` (and the right `Model`), or drop the link. |
| `X.f: the name 'status' is reserved for list queries (q, status, sort, offset, limit), so it could not be filtered on; rename the Java field` | Rename the field (3.3). On an extension too. |
| `X.f: add @CmsRecords to store this list of R as records in one column` (and `make R extend dev.aquilacms.cms.content.RecordModel`) | A `List` of a class of your own is a list of records, which needs the annotation (3.12). |
| `X.f: @CmsRecords needs a list of records; declare the field as List<X>, with X a record class or a @CmsRecordBase` | It is on something else than a `List<X>`, or X is a wildcard or type variable. |
| `X.f: the CMS must know how long the column of a list of records is; add @Column(length = N) and make the column varchar(N)` | As it says. `@Lob`, `@JdbcTypeCode` and `columnDefinition` hide the length, so remove them. |
| `X.f: R is abstract, so the CMS can't tell which classes the list may hold; add @CmsRecordBase to it` (or `is an interface`) | Add it, or name a concrete class. |
| `X.f: no record class extends B, so the list could never hold anything` | The `@CmsRecordBase` has no concrete subclass in the scanned packages. Write one there, or list yours in a `CmsRecordClasses` bean. |
| `X.f: R is used as a record class but does not extend dev.aquilacms.cms.content.RecordModel` | Extend it. For a class listed in a bean, the message starts with `CmsRecordClasses` in place of `X.f`; the same goes for the next two. |
| `X.f: R is abstract, but a record class must be concrete` | List its subclasses in the `CmsRecordClasses` bean instead. |
| `X.f: R needs a public constructor without arguments` | Add one. A nested class must be `static`, too. |
| `Two record classes have the name 'n': A and B` | Names are unique across the site. Rename one, or give it `@CmsRecord(name = ...)`. |
| `R: @CmsRecord(name = ...) must not be blank` | Fill it in, or remove the annotation. |
| `R.f: @A has no meaning here, because a record is not an entity` | Remove the JPA annotation. Use `MediaRef` for a media file, `LinkRef<X>` for a link. |
| `R.f: this field of a record class would not be stored; add @CmsField to it, or mark it transient` | As it says (3.12). In a base class too; R is then the base. |
| `R.f: a record is data in a column, so it can't hold the entity E, only its id; declare the field as LinkRef<E>` (or `MediaRef`, or a `List` of either) | As it says (3.12). |
| `R.f: a link must say what it links to; declare it as LinkRef<X> with X a @CmsType` | The `LinkRef` is raw, or has a wildcard. |
| `R.f: names starting with '_' are reserved for the CMS's own keys in a stored record` | Rename the Java field. |
| `X.f: listed is not available on a list of records` (or `inside a record`; or `title`, `searchable`, `filterable`) | Remove the attribute. |
| `X implements Publishable but has no persistent field 'publication' of type Publication` (or `SoftDeletable` and `'softDeletion' of type SoftDeletion`) | Name the embedded field exactly so, and don't make it `transient` or `@Transient` (3.4). |
| `X: @CmsType(defaultSort = "S") cannot sort by 'k'` | Use a key that lists can be sorted by (3.7), or drop `defaultSort`. |
| `Y is an @Extends class and must not carry @CmsType` | Extensions belong to their target; remove `@CmsType`. |
| `Y.f clashes with a field of the same name on X or another extension` | Rename it: field names are shared (3.9). |
| `Y.f: the title field must be on X itself, not on an extension` | Move the title. |
| `@Extends class Y must extend dev.aquilacms.core.Model` | Extend `Model`. |
| `Y extends X, which is itself an extension` | Extend the entity X extends instead. |
| `Y extends X, which is neither a managed entity nor the base of a @DefaultEntity` | Check the target is an `@Entity` in an entity-scanned package. |
| `Y needs exactly one @OneToOne @MapsId field of type X (found N)`, or `... of type X or B (found N)` when `@Extends` names a base `B` | Add the one field (3.9). Type it with the base, or with the live class X. A `targetEntity` that names something else does not count. |
| `Y extends D, which has been replaced by R. Extend the base B or the replacement instead` | Name the base or the replacement. |
| `@DefaultEntity D must be a concrete @Entity whose direct superclass is an abstract @MappedSuperclass` | Fix the module's class shape (3.10). |
| `Two @DefaultEntity classes share the base B: A and C` | Only one default per base. |
| `Entities [...] replace the same default D: only one may extend B` | Only one site entity may replace a default. |
| `The application's ManagedClassNameFilter keeps several entities for the replaceable base B: [...]. Have it keep exactly one of them, or remove it to use Aquila's (see DefaultEntityFilter)` | Your own filter lets through both the default and a replacement, or two replacements. Make it drop all but one (3.10). |
| `X.f is typed with B. The application's ManagedClassNameFilter keeps no entity for the replaceable base B (it drops [...]). Have it keep exactly one of them, or remove it to use Aquila's (see DefaultEntityFilter)` (or `X.f names B`, or `Y extends B`; B may also be one of the dropped entities) | Your own filter drops every entity under B, which is allowed, but X.f or the extension Y is kept and still points at B. Let one entity through, or drop X or Y as well (3.10). |
| `X.f is typed with B. The application's PersistenceManagedTypes keeps no entity for the replaceable base B (it leaves out [...]). Have it list exactly one of them, or leave their package out of the entity scan` (same variants) | The same rule for your own list of classes: it leaves out the entity that is live for B, while X or Y, which it lists, still points at B. List that entity, or leave X or Y out too. If your list names the default while a replacement is in the entity scan, list the replacement instead, or take it out of the scan. |
| `D is a @DefaultEntity that a site entity replaces, but it is still managed. An EntityManagerFactory or list of managed types defined by the application lists it; have it leave the class out` | Hibernate was given D as well as its replacement. Look for an `EntityManagerFactory` or `PersistenceManagedTypes` bean of your own that lists D, and leave D out. (A filter that keeps both gets the "keeps several entities" error above.) |
| `C is still managed, although the application's ManagedClassNameFilter leaves it out. An EntityManagerFactory or list of managed types defined by the application bypasses that filter; have it leave the class out too` | The same, for a class that is not a `@DefaultEntity`: your filter chose another class over C, but your own JPA setup still lists C. |
| `X.f names D, which has been replaced by R. Use the base B or the replacement instead` | A `targetEntity` names a replaced default. Type the field with the base and drop the `targetEntity`. |
| `X.f is typed with D, which has been replaced by R. Use the base B or the replacement instead` | The same, for a field (or a collection's element) whose Java type is the replaced default. Type it with the base. |
| `X.f is typed with D, which has been replaced by R. Use the replacement instead (an @Embeddable can't hold an association to the base yet)` (or `X.f names D`) | The same, for a field of an `@Embeddable`, even one that no entity uses. Type it with R, or move the association to the entity and type it with the base. |
| `X.f names B in targetEntity. Aquila points a field typed with a replaceable base at the active class, but can't change a targetEntity. Remove the targetEntity and type the field with B` | A `targetEntity` names a replaceable base. Do as it says; the field then follows the live class. |
| `X.f is typed with T, an abstract @MappedSuperclass; it must be typed with an entity, or with the base of a @DefaultEntity` (or `X.f names T` when a `targetEntity` does) | T has no table, and no `@DefaultEntity` directly under it, so there is nothing to point at. |
| `X.f: Map-valued associations to a replaceable base are not supported yet; use a List or Set instead` | As it says. |
| `X.f: associations to a replaceable base inside an @Embeddable are not supported yet; move the association to the entity` | As it says. |
| `X.f: Aquila can't read the collection's element type; use a concrete element type (such as List<Page>) or set targetEntity` | The collection is raw, or its element is a wildcard or type variable (`List<? extends AbstractPage>`, `List<T>`). `List<AbstractPage>` is fine. |
| `X.f sets @ManyToOne(a), which Aquila doesn't know how to keep when it retargets the field; remove it, or type the field with a concrete entity` | The annotation (whichever of the four it is) has an attribute `a` that is not in Jakarta Persistence 3.2, from a newer JPA version. Aquila stops rather than risk losing it. |
| `Associations typed with a replaceable base need hibernate.xml_mapping_enabled left on, because Aquila points them at the active class through a generated orm.xml, but this application sets it to false. Remove that setting, or type these fields with a concrete entity: X.f, ...` | As it says (section 9, limit 20). |
| `X.f is in aquila.core.association-targets but is not an association; leave that setting to Aquila` (or `but the class has no such field`) | That Hibernate setting is how Aquila passes its list; remove yours. |
| `Hibernate did not retarget X.f to R; on entity E it points at T. Either the application sets up JPA itself, or Hibernate V treats Aquila's generated orm.xml differently. Type the field with a concrete entity or set targetEntity, and see 'Limits' in docs/using-aquila-cms.md` (or `it is not mapped` instead of `it points at T`) | A safety check once Hibernate has started, which you should not normally see. It can appear after an upgrade to a Hibernate version that reads the XML differently, or when your own JPA setup starts but maps the field otherwise (section 9, limit 20). |
| `aquila.cms.admin.password-hash must be set` / `must be an encoded hash like {bcrypt}...` | Section 5. |
| `Aquila CMS supports PostgreSQL and H2; detected V` | Section 8. |

Hibernate's own `ddl-auto: validate` errors (missing column, wrong type) are the other kind you will meet: they mean the
migration and the entity disagree (3.5). One more of Hibernate's own points at an unsupported JPA setup:
`org.hibernate.AnnotationException: Association 'X.f' targets the type 'T' which is not an '@Entity' type`, with a
replaceable base as T (section 9, limit 20).

Two checks only **warn** and let the application start. The first logs a WARN once at startup for each concrete class
carrying `@CmsType` (directly or inherited) that Hibernate did not map:
`X is marked @CmsType but is not a JPA entity, so the CMS ignores it. Add @Entity to make it a content type.` (or "Add
@Entity and extend dev.aquilacms.core.Model" when the class does not extend `Model` yet). It looks in the packages Boot
scans for entities (your application's packages, or your `@EntityScan`). Abstract classes and `@MappedSuperclass` bases are left alone, since they are legitimate `@CmsType`
bases, and so is a class that already has `@Entity` but was left out on purpose, such as a replaced `@DefaultEntity`
(3.10). The second, `X: default sort key 'k' is left out of public lists because the field is not in the public API`,
means a public type's `defaultSort` names a field the public API does not show; public lists sort without it (3.7).

The errors and warnings of `aquila-page` are in its README, those of a module's migrations and admin screens in 15.2 and 15.3.

### 3.12 A list of records (`@CmsRecords`)

Some content is a short list of small things that belong to one item: an author's links, the sections of a post. Such a
list doesn't need a content type of its own. Declare it as a **repeater** field: an ordered list of *records*, stored as
JSON in one column of the item's own row. The admin edits it, the server validates it, and drafts, publishing, the public
API and "in use" cover it, with nothing more to write.

**A plain list.** This is the `example-site`'s author:

```java
public class AuthorLink extends RecordModel {          // a record class: no @Entity, no table
    @CmsField @NotBlank @Size(max = 80)
    private String label;

    @CmsField @NotBlank @Size(max = 500)
    private String url;

    // public getters and setters
}

@Entity
@Table(name = "author")
@CmsType(apiId = "author", publicApi = true)
public class Author extends Model implements SoftDeletable {   // the content type: an entity, as in 3.1
    @CmsField
    @CmsRecords                                        // "this column holds records"
    @Column(length = 20000)
    private List<AuthorLink> links = new ArrayList<>();
    // the other fields, getters and setters
}
```

```sql
alter table author add column links varchar(20000);
```

- **A record class extends `RecordModel`**, as an entity extends `Model`. It is a plain class: not an entity, not a Spring
  bean. It needs a public constructor without arguments (Java supplies one if you write none) and a public getter and
  setter for each `@CmsField`.
- **Every field of a record class is a `@CmsField`, or `transient`.** Any other field would lose its value at the next save,
  as a record has no columns of its own, so it stops startup. Mark a field `transient` (Java's own keyword) if it is not
  meant to be stored, such as a computed value. `static` fields are left alone.
- **Setters must accept `null`.** A cleared input arrives as `null`. A setter that throws on it makes the save fail with
  "has the wrong type", or, for a value that is already stored, makes the record unreadable (see below).
- **Bean Validation works inside a record** as on an entity. An error is keyed by its place, counted from 0:
  `links[1].label`. The admin shows it beside that field.
- **`@Column(length = N)` is required**, with a `varchar(N)` in the migration. N counts the characters of the JSON for the
  whole list: the keys, the ids and the CMS's own notes (`_refs`, below) as well as the texts. Take it generously. A list
  that doesn't fit is a field error, "is too long: 20001 of at most 20000 characters". `@Lob` and `columnDefinition` are
  refused, because the CMS could not know the length then.
- **`title`, `listed`, `searchable` and `filterable`** are refused on a repeater and on the fields inside a record.
- Any entity can have such a list, also an extension (3.9).

**A mixed list** holds records of several classes, each with its own fields. Mark their common base, an abstract class or an
interface, with `@CmsRecordBase`:

```java
@CmsRecordBase(suffix = "Section")
public abstract class Section extends RecordModel {
    @CmsField private String anchor;                   // a field of every section
    // getter and setter
}

public class TextSection extends Section {             // stored as "text"
    @CmsField private String heading;
    @CmsField(type = CmsFieldType.RICH_TEXT) private String body;
    // getters and setters
}

public class ImageGallerySection extends Section {     // stored as "image-gallery"
    @CmsField private List<MediaRef> images = new ArrayList<>();
    @CmsField private LinkRef<Author> photographer;
    @CmsField private List<AuthorLink> links = new ArrayList<>();      // a list inside a record
    // getters and setters
}

// in the post
@CmsField @CmsRecords @Column(length = 1000000)
private List<Section> sections = new ArrayList<>();
```

- **The element type decides.** With a concrete class every record is of exactly that class. With a `@CmsRecordBase` a
  record may be of any concrete subclass, and Add in the admin is a menu of them.
- **The subclasses are found by themselves** in the packages Spring Boot scans: that of your `@SpringBootApplication`
  class and below. List classes from elsewhere in a bean, which is also how a module ships its own:

```java
@Bean
CmsRecordClasses shopRecordClasses() { return CmsRecordClasses.of(PriceSection.class, OfferSection.class); }
```

- **A record type has a name**, which is stored with each record: the class name without the base's `suffix`, in lower-case
  words joined by hyphens. `AuthorLink` is `author-link`. Names are unique across the whole site.
- **Before you rename a class, pin its name** with `@CmsRecord(name = "text")`. Without it the new class name gives a new
  record type name, and the stored records no longer have a class.
- **Labels** follow 3.8, with the record class as the key: `ImageGallerySection=Gallery` for the record,
  `ImageGallerySection.images` and `ImageGallerySection.images.help` for a field, `ImageGallerySection.anchor` for one it
  inherits. Without a key the record's label is its readable name without the suffix: "Image gallery".

**What a record may hold.** The Java type alone decides, as there are no JPA annotations in a record:

| In the record class | CMS type |
|---|---|
| `String`, numbers, `boolean`, `LocalDate`, `Instant`, an `enum`, `String` with `options` | as on an entity (3.4) |
| `List<String>` | `tags`, without `@ElementCollection` |
| `MediaRef`, `List<MediaRef>` | `media`, `mediaList` (in order) |
| `LinkRef<T>`, `List<LinkRef<T>>` | `link`, `links`; `T` is a `@CmsType` entity or a replaceable base (3.10) |
| `List<R>`, with `R` a record class or a `@CmsRecordBase` | `repeater`, to any depth, without `@CmsRecords` or `@Column`; a class may contain itself |

- **A record holds ids, not entities.** `MediaRef` and `LinkRef<T>` are small values with an `id()`, because data in a
  column can't be a JPA relation. Code that needs the entity loads it: `authors.findById(section.getPhotographer().id())`.
- **A text inside a record has no maximum length unless it has `@Size(max)`**, since it has no column of its own.
- **Field names that start with `_` are refused.** The CMS uses such names itself: `_type`, `_id` and `_refs` in what it
  stores, and `_unknown` and `_reason` in what it sends to the admin. (`status`, `sort` and the other reserved names of 3.3
  are free here.)

**What is stored.** One JSON array per list; an empty list is `NULL` in the database and an empty list in Java:

```json
[
  {"_type": "text", "_id": "k3f9x2ab41qz", "anchor": null, "heading": "Welcome", "body": "<p>Hello</p>"},
  {"_type": "image-gallery", "_id": "p0d41mzz7c2e", "anchor": "photos", "images": [12, 15], "photographer": 3, "links": [],
   "_refs": {"media": [12, 15], "items": [["author", 3]]}}
]
```

- `_type` is the record type name. `_id` identifies the record within its item and never changes; in Java it is
  `getRecordId()`, and a record made with `new` has one from the start. In a Vue `v-for` it is the `:key`.
- `_refs` notes the media and items the record refers to, for the day its class is gone. It is left out when there are none,
  and neither the admin nor the public API ever shows it.
- **The public API** gives the same list with media and links as objects, as at the top level (3.4), and without `_refs`.
  See "Repeater fields" in `aquila-cms/client/README.md` for the TypeScript side.

**When the class no longer fits the data.** Code changes, and stored records stay behind:

| What changed | What happens to a stored record |
|---|---|
| A field was added | It gets the Java class's default for that field. |
| A field was removed (or renamed) | Its stored value is dropped the next time the list is written. |
| The class was deleted, or renamed without `@CmsRecord(name)` | The record is **unread**: the admin shows "Unknown type `x`". |
| A stored value doesn't fit its field any more: an enum constant is gone, a `String` became a number | The record is **unread**: the admin shows "Can't be read:" with the field and the reason. The log has one warning per field. |

An unread record is not lost, and the item still loads:

- **It is kept exactly as stored** by every save, in the admin or in code. The admin's own editor can only remove it.
- **Your code and the public API don't see it.** `getLinks()` returns the others.
- **What it refers to stays protected**, through its `_refs`: an image that only such a record uses can't be deleted.
- **It comes back by itself** when the class fits the data again.
- **It keeps its position, not its neighbours.** The second record of the stored list is the second one again after code has
  moved the others, or the last one if the list has become shorter.
- A *new* record of an unknown type is refused: "unknown record type 'x'".

**Working with the list in code.** Change the list you got, inside a transaction, and Hibernate writes it at the end of the
transaction; it compares the content, so it notices a setter called on one record too.

```java
AuthorLink link = new AuthorLink();
link.setLabel("Website");
link.setUrl("https://example.org");
author.getLinks().add(link);                           // good: the same list
author.getLinks().removeIf(l -> l.getUrl().isBlank()); // good
author.setLinks(author.getLinks().stream().sorted(byLabel).toList());   // drops the unread records
```

- **Replacing the list with a fresh one drops the records the code can't read**, because only the original list carries them.
  Collecting a stream does that too. Use `add`, `removeIf` and `sort` on the list itself.
- **On an entity, the CMS reads the Java field, not the getter**, for the admin and the public API alike. So a getter that
  filters or sorts has no effect there. It writes through the setter, and then puts its own list straight into the field
  if there are unread records in it, so a setter that copies the list can't lose them.
- **In a record class, let the getter and setter of a list use the list itself**, not a copy (`List.copyOf(links)`). The CMS
  does go through them there. If a copy would lose an unread record inside, the whole surrounding record becomes unread,
  with a reason that names the field, until the class stops copying.
- **Put only records of the list's own classes in it.** Java lets you add a subclass of `AuthorLink` to a `List<AuthorLink>`,
  but saving it fails, with "... is not one of the site's record classes" or "... can't be stored in this list of records".
- **Saving through your own repository skips the CMS's work.** The rules inside the records are not checked, their rich text
  is not cleaned, and neither the "in use" records nor `_refs` are updated until the item is next saved through the CMS.
  Until then an image that your code put in a record can be deleted. The same goes for records that a migration inserts.
- **Give inserted records an `_id`**, any text that is unique in the item. One without gets a new id each time it is loaded,
  so saving a published item without changing it shows "changes pending", until it is published once.
- **Not too early at startup.** The record classes are looked up while the application starts. Code that loads such items at
  startup belongs in an `ApplicationRunner`; earlier it fails with "was read or written before the CMS had looked up the
  site's record classes". The same error appears when the CMS is switched off (`aquila.cms.enabled=false`).

**Publishing and unpublishing.** A draft holds the whole list, so Discard brings every record back. Publish checks all rules
inside the records again. Unpublish also refuses a record that breaks a Bean Validation rule, as it does for the item's own
fields, but lets a select through whose value has left its `options` list (15.4).

The editor in the admin is described in section 11, how a module replaces it in 15.3, and the limits in section 9, limit 25.
The startup errors are in 3.11.

## 4. Properties

Set these in the host's `application.yml`. Only the password hash is required.

| Property | Default | Meaning |
|---|---|---|
| `aquila.cms.enabled` | `true` | Set `false` to switch the CMS off (no CMS endpoints, no CMS tables touched). **Host security then needs care**: see limit 9 below. **So does any host entity that references `MediaAsset`**: with the CMS off its package is not scanned and startup fails (limit 17). |
| `aquila.cms.site-name` | `CMS` | Shown in the admin header; returned by `GET /cms/api/admin/config`. |
| `aquila.cms.admin.username` | `admin` | The one CMS admin account. |
| `aquila.cms.admin.password-hash` | none (**required**) | bcrypt hash, with the `{bcrypt}` prefix. Never a plain password. |
| `aquila.cms.media.storage-path` | `./data/cms-media` | Folder where uploaded files are stored on disk. |
| `aquila.cms.media.max-upload-size` | `10MB` | Largest upload; bigger ones get a 413 problem response. |
| `aquila.cms.public-base-url` | none | Base URL used to build absolute media URLs in the public API (if unset, root-relative `/cms/media/...` URLs are returned). |
| `aquila.cms.cors.allowed-origins` | empty (CORS off) | Origins allowed to make cross-origin GET reads of the public API (`/cms/api/content`, `/cms/api/types`, `/cms/media`). Admin endpoints never get CORS. |
| `aquila.page.enabled` | `true` | Only with the `aquila-page` module: set `false` to switch pages off (see its README). It is off as well when `aquila.cms.enabled` is `false`. |

```yaml
aquila:
  cms:
    site-name: My Portfolio
    admin:
      username: admin
      password-hash: "{bcrypt}$2a$10$..."
    media:
      storage-path: ./data/cms-media
      max-upload-size: 10MB
```

`application.yml` is Spring Boot's configuration file. Spring binds the `aquila.cms.*` keys onto a typed
class (`AquilaCmsProperties`), so a value of the wrong type stops the startup. A misspelt key is ignored, so check the
spelling when a setting seems to have no effect.

## 5. Generating the password hash

Using the module's helper (run it on any classpath that contains the module and `spring-security-crypto`, for example
the host's):

```bash
java -cp <classpath> dev.aquilacms.cms.tools.HashPassword 'my-password'
# {bcrypt}$2a$10$....
```

Or with Apache's `htpasswd`, adding the `{bcrypt}` prefix yourself:

```bash
echo "{bcrypt}$(htpasswd -bnBC 10 "" 'my-password' | tr -d ':\n')"
```

Paste the whole `{bcrypt}...` string into `aquila.cms.admin.password-hash`. In YAML, quote it (it contains `$` and `{`).
The `example-site` ships the hash of `admin`/`admin`: demo only, never reuse it.

## 6. Host multipart limits

Spring Boot limits uploads by itself: `spring.servlet.multipart.max-file-size` (default **1MB**) and
`spring.servlet.multipart.max-request-size` (default 10MB). These apply before the CMS sees the file, so a host that
leaves them low rejects uploads the CMS would have accepted.

- At startup the module logs a **WARN** when `max-file-size` is below `aquila.cms.media.max-upload-size`, or `max-request-size` is below or equal to it. The
  message names the property to raise. A multipart request carries a little framing around the file, so
  `max-request-size` needs headroom above `max-upload-size`. Keep both host limits strictly above the module limit
  (the `example-site` uses 11MB and 12MB against the module's 10MB, so it starts without the WARN).
- Over the module's own limit: **413** with a `application/problem+json` body.
- Over a lower host limit, for `/cms/` paths: also turned into a 413 problem+json (by `CmsUploadLimitExceptionResolver`).
- Not covered: hosts that move the DispatcherServlet with `spring.mvc.servlet.path`; they get a bare 413.

## 7. `ddl-auto` results

`spring.jpa.hibernate.ddl-auto` tells Hibernate whether to touch the schema. The module creates its `cms_*` tables with
its own Flyway migrations, so Hibernate should not.

- `validate` (recommended, what the `example-site` uses): safe. Hibernate only checks that entities match tables, which
  also catches a migration that disagrees with your content-type entity (section 3.5).
- `update`: safe. `HostCompatibilityIT.ddlAutoUpdateAlsoStarts` boots the host with `ddl-auto=update` and the test showed
  that the context starts, both Flyway histories are populated, and the full CMS flow (login, create item, publish,
  public read) still works.
- `create` / `create-drop`: **unsupported**. They drop and recreate tables, which destroys the CMS tables (and the CMS's
  Flyway history no longer matches). Not tested; do not use.
- `none`: fine, but then you are responsible for the host's own schema.

Flyway ordering: the CMS runs its Flyway **after** the host's Flyway (if the host has one) and **before** Hibernate.
Its history table is `cms_flyway_history` (`CMS_FLYWAY_HISTORY` on H2), so it never mixes with the host's
`flyway_schema_history`. (On H2 the host's table is created lower case and quoted, so query it as
`"flyway_schema_history"`.)

A module's migrations (15.2) come after the CMS's and also before Hibernate, each module with a history table of its own.
For `aquila-page` that is `aquila_page_flyway_history` (`AQUILA_PAGE_FLYWAY_HISTORY` on H2).

A history table is where Flyway notes which migrations a database has had. At startup it runs those that are not in it
yet, in the order of their versions, so there is no command to run after an upgrade.

## 8. Supported databases

PostgreSQL and H2. Any other database makes startup fail with
`Aquila CMS supports PostgreSQL and H2; detected <vendor>`. MySQL/MariaDB support is planned (the migrations are not
written yet). The module has a PostgreSQL integration test using Testcontainers; it is skipped when Docker is not
available, so the PostgreSQL migrations are untested until it has run on a machine with Docker. The same goes for
`aquila-page`: its PostgreSQL migration has never run either. Lists of records (3.12) have never been run on PostgreSQL
either. Their column is a plain `varchar`, chosen because it means the same on both databases.

**When you upgrade Hibernate** (usually by upgrading Spring Boot), check the lists of records. `@CmsRecords` carries
Hibernate's `@Type`, whose `UserType` learns which field it is on through a constructor with the parameters `(CmsRecords,
UserTypeCreationContext)`. Hibernate 7.4.15 still marks `UserTypeCreationContext` as incubating, so a minor release may
change it. For whoever works on the CMS itself: `aquila-cms` compiles against the `hibernate-models` artifact (scope
`provided`), whose version Spring Boot does not manage, so set `hibernate-models.version` in `aquila-cms/pom.xml` to the one
that the new `hibernate-core` names.

## 9. API reference

Admin = needs a logged-in admin session (cookie `JSESSIONID`) **and**, for POST/PUT/DELETE, the CSRF header (below).
Errors from CMS endpoints are RFC 9457 `application/problem+json`; validation failures are 400 with an `errors` map keyed
by field key. This includes framework errors such as a non-numeric id (400) and unexpected failures (500 with a generic
message; the cause is logged). The exceptions are 405 and 415 raised before any handler is chosen (for example a wrong
HTTP method on a URL no CMS controller serves), which keep Spring Boot's default error JSON.

### Login flow

1. `GET /cms/api/admin/config` sets the cookie `CMS-XSRF-TOKEN`.
2. `POST /cms/api/admin/login` with JSON `{"username","password"}`, the cookie, and the header `X-CMS-XSRF-TOKEN` set to
   the cookie's value. Success is 200 and sets `JSESSIONID`.
3. Login **rotates** the CSRF token: the login response sets a new `CMS-XSRF-TOKEN`; use that value for every later
   mutating call.

### Public (no login)

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/cms/api/content/{apiId}` | public | Items of a type: `{items, total}`. A `Publishable` type returns published items that are not in the trash; any other type is served only with `@CmsType(publicApi = true)` and answers 404 otherwise. Each item is `{id, slug, publishedAt, updatedAt, data}` (`slug` and `publishedAt` are `null` for a type that is not `Publishable`). Query: `limit` (default 20, at most 100), `offset`, `sort` (`-` for descending; default `-publishedAt` for a `Publishable` type, else `-updatedAt`), and every other parameter as an equality filter on a field. See 3.7 for which fields filter and sort. A bad `limit`, `offset`, filter value or key, or sort key is a 400 with an `errors` entry. |
| GET | `/cms/api/content/{apiId}/{key}` | public | One item. `{key}` is the **slug** for a `Publishable` type and the **id** for any other public type. A draft, a trashed item or anything else not visible is a 404. |
| GET | `/cms/api/types/{apiId}` | public | A public type's schema: `{apiId, name, description, titleFieldKey, fields: [{key, label, type, required, options}], records}`. `key` is the Java field name; `type` is one of `text`, `longText`, `richText`, `number`, `boolean`, `date`, `dateTime`, `select`, `tags`, `media`, `mediaList`, `link`, `links`, `repeater`; `options` carries a select's choices with their labels (an enum's constants, or what the bean of `@CmsField(options = ...)` lists, 15.4) and, for a link, `target`: the target type's `apiId`. For a repeater `options` is `{records: [names], mixed}`, and the type's `records` describes each record class by name, nested ones too: `{"author-link": {name, label, fields}}` (3.12). Extension fields are listed as if they were the type's own. A link to a type the public API does not serve is not listed (3.4). |
| GET | `/cms/media/{id}/{filename}` | public | A media file (long cache; SVGs are sandboxed). |
| GET | `/cms/api/admin/config` | public | `{"siteName": ..., "plugins": [...]}`; `plugins` lists the scripts and stylesheets of modules' admin screens (15.3). Also hands out the CSRF cookie. |

`data` holds **only the `@CmsField` fields**, keyed by field name, with the values of the table in 3.4. In the public
API a `link` to an unpublished or trashed item is `null`, and `links` leaves such items out. A `link` or `links` field
whose target type the public API does not serve is not in `data` at all (3.4).

### Admin

`{apiId}` is a content type's `@CmsType(apiId)`. An unknown one is a 404.

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/cms/api/admin/login` | public | Log in (no session needed; CSRF header needed). |
| POST | `/cms/api/admin/logout` | admin session | Log out and rotate the CSRF token. |
| GET | `/cms/api/admin/me` | admin session | Current user, or 401. |
| GET | `/cms/api/admin/types` | admin session | The content types, read-only: per type `apiId`, `name`, `plural`, `description`, `titleFieldKey`, `publishable`, `softDeletable`, `publicApi`, `defaultSort`, `fields` (`key`, `label`, `help`, `type`, `required`, `listed`, `searchable`, `filterable`, `options`), `sections` (the form's groups: the type's own, then one per extension) and `records` (the record classes of its repeater fields, by name). This is what the admin app builds its lists and forms from. |
| GET | `/cms/api/admin/types/{apiId}` | admin session | One type, same shape. |
| GET | `/cms/api/admin/types/{apiId}/items` | admin session | List items. Query: `q` (case-insensitive search over the title and `searchable` fields), `status` (`ANY` (default, everything not in the trash), `DRAFT`, `PUBLISHED`, `TRASHED`), `sort`, `offset`, `limit` (default 25, at most 100), and every other parameter as an equality filter (3.7). `DRAFT` / `PUBLISHED` need a `Publishable` type and `TRASHED` a `SoftDeletable` one, otherwise a 400. Response `{items, total}`; a row carries the live data and `hasPendingRevision`. |
| POST | `/cms/api/admin/types/{apiId}/items` | admin session | Create (201): `{slug?, data:{...}}`. A blank slug is generated from the title. 400 with `errors` keyed by field name on invalid data, or by the place inside a list of records (`links[1].url`). |
| GET | `/cms/api/admin/types/{apiId}/items/{id}` | admin session | One item as the editor sees it: the live data with any pending revision laid over it. `{id, typeApiId, title, data, publication:{slug,status,publishedAt}, hasPendingRevision, trashed, createdAt, updatedAt}` (`publication` is `null` for a type that is not `Publishable`). |
| PUT | `/cms/api/admin/types/{apiId}/items/{id}` | admin session | Update. On a published item this stores a pending revision and leaves the live row alone. |
| DELETE | `/cms/api/admin/types/{apiId}/items/{id}` | admin session | Delete (204). A `SoftDeletable` item goes to the trash; with `?permanent=true` it is deleted for good (only from the trash, otherwise 409). A type with no trash is deleted for good. A permanent delete is refused with 409 and a reason while something refers to the item. |
| POST | `/cms/api/admin/types/{apiId}/items/{id}/publish` | admin session | Publish (applies the pending revision). |
| POST | `/cms/api/admin/types/{apiId}/items/{id}/unpublish` | admin session | Back to draft (applies the pending revision first). |
| POST | `/cms/api/admin/types/{apiId}/items/{id}/discard` | admin session | Drop the pending revision (409 if there is none). |
| POST | `/cms/api/admin/types/{apiId}/items/{id}/restore` | admin session | Take an item out of the trash. |
| POST | `/cms/api/admin/types/{apiId}/bulk` | admin session | `{action, ids}` with `action` one of `publish`, `delete`, `restore`, `deletePermanently`. Each id is its own transaction, so one failure never stops the rest: `{succeeded: [ids], failed: [{id, title, error}]}`. A missing id or an id of another type is a failure entry, not an error. |
| GET | `/cms/api/admin/types/{apiId}/options` | admin session | Link-picker options: `[{id, title}]`. Query: `q` (title search), `limit` (default 20). |
| GET | `/cms/api/admin/media` | admin session | List media. |
| POST | `/cms/api/admin/media` | admin session | Upload (multipart, field `file`, optional `altText`). jpeg, png, webp, gif, svg, pdf only (sniffed from content). |
| PUT | `/cms/api/admin/media/{id}` | admin session | Change alt text. |
| GET | `/cms/api/admin/media/{id}/usage` | admin session | What uses this file: `[{typeApiId, itemId, title, via}]` (media fields, rich text, lists of records and pending edits). |
| DELETE | `/cms/api/admin/media/{id}` | admin session | Delete (refused while used). |
| GET | `/cms/api/admin/page/templates` | admin session | Only with `aquila-page`: the declared page templates, `[{key, name, view}]`, ordered by name (see its README). |

Anything else under `/cms/**` needs an admin session (401 otherwise, 403 for a missing CSRF token).

### Behaviours worth knowing

- **Pending edits.** Editing a published item stores the edit as a pending revision; the public API keeps serving the
  live row until Publish (section 3.6, and the admin screen in section 11).
- **Rich text.** Allowed tags: `p h2 h3 h4 strong em u s a ul ol li blockquote code pre br hr img`. Links may be
  `http`, `https`, `mailto` or root-relative (`/path`); links get `rel="nofollow noopener"`. Images are allowed only
  from the media library (the id is checked; the `src` is rebuilt by the server). Scripts, event handlers and
  `javascript:` links are stripped on save. Content that is empty after cleaning (`<p></p>`) counts as empty.
- **Public query parameters.** `limit`, `offset` and `sort` are reserved (and, with the admin's `q` and `status`, are
  not allowed as field names: 3.3). `limit` defaults to 20 and is capped at 100 (the admin list: 25 and 100).
- **Slugs.** Titles become readable ASCII slugs (`Café déjà vu` becomes `cafe-deja-vu`; nothing usable becomes
  `entry`); duplicates get `-2`, `-3`. An explicit slug that collides, even with a trashed item, is a 400 on `slug`. Add a
  unique constraint on `slug` in your migration (section 3.5).

### Limits and host-side effects

1. **Request firewall.** Once the module is present, Spring Security's `StrictHttpFirewall` checks **all** host URLs, not
   just `/cms/**`: it answers 400 to `;` path parameters (`;jsessionid`), encoded slashes and unusual HTTP methods.
   Hosts needing WebDAV or custom methods must configure their own `HttpFirewall` bean.
2. **"Using generated security password" log line.** In a host with no security config of its own, Boot logs this at
   startup. It is Boot's normal behaviour when spring-security is on the classpath; the CMS never uses that user, and
   the host's pages stay open.
3. **Upload limits.** See section 6.
4. **Context paths.** `server.servlet.context-path` is not supported in v1 (the CSRF cookie path is `/cms`).
5. **JPA scanning.** Hosts must not declare `@EnableJpaRepositories` or `@EntityScan` without including the
   `dev.aquilacms.cms` packages; doing so stops the CMS's entities and repositories from registering. One DataSource and
   one EntityManagerFactory are assumed. Your content-type entities are found in your own packages the same way (the
   packages Boot scans, or your `@EntityScan`), and so are replaced defaults (section 3.10). With `aquila-page`, an
   `@EntityScan` of yours must include `dev.aquilacms.page` too.
6. **Flyway.** See section 7 (CMS Flyway after the host's, before Hibernate; own history table).
7. **Docker.** The PostgreSQL integration test needs Docker (Testcontainers) and is skipped without it.
8. **Host security.** Define your own `SecurityFilterChain` freely, with default order and no conflict: the CMS chain
   claims only `/cms/**` and has the highest precedence there, so host credentials never open the CMS and CMS
   login never opens host pages. Do not add `securityMatcher("/cms/**")` yourself.
9. **`aquila.cms.enabled=false` and host security.** The module's security chain is what stops Spring Boot's default
   security (every URL needs a login, HTTP Basic with a generated password) from being created. With the module
   switched off that default comes back as soon as spring-security is on the classpath, and **every host URL answers
   401**. When you disable the module, define your own `SecurityFilterChain` bean, or exclude Boot's servlet web
   security auto-configuration (`org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration`).
   This is pinned by a test (`AutoConfigurationSwitchTest`).
10. **Bean and entity names.** The module's Spring Data repositories are `CmsMediaAssetRepository`,
    `CmsRevisionRepository` and `CmsReferenceRepository`, and its JPA entities are named `CmsMediaAsset`, `CmsRevision`
    and `CmsReference` (tables `cms_*`), so a host's own `Revision` or `Reference` entity does not clash. Module `@Bean`
    methods use an `aquilaCms` prefix (`aquilaCore` in `aquila-core`, `aquilaPage` in `aquila-page`, whose entity is
    named `AquilaPage`). Your content-type entities keep their own names:
    the CMS finds them through JPA's metamodel and builds its own internal repositories for them, so you write none.
    `aquila-core` adds a `ManagedClassNameFilter` bean (`DefaultEntityFilter`) that leaves replaced `@DefaultEntity`
    classes out of Hibernate. A host that defines its **own** `ManagedClassNameFilter` takes over (Aquila's backs off),
    and it must then keep at most one entity per replaceable base, and exactly one for a base that something it keeps
    points at, or startup fails (sections 3.10 and 3.11).
11. **Host error handling and JSON.** CMS error handling runs first for CMS controllers only, so a host's catch-all
    `@ExceptionHandler(Exception.class)` advice does not see CMS errors (it still handles the host's). The CMS JSON field
    names are fixed (`@JsonProperty`), so a host's global Jackson naming strategy (for example snake_case) does not
    rename them.
12. **Spring Data REST.** If the host adds Spring Data REST, it would export the CMS repositories as REST endpoints
    too. Set `spring.data.rest.detection-strategy=annotated` (only repositories carrying `@RepositoryRestResource` are
    exported) or an equivalent exclusion.
13. **Media URLs.** The filename segment of `/cms/media/{id}/{name}` is cosmetic (the file is found by id). It is
    sanitised to `[A-Za-z0-9._-]` (anything else becomes `-`, empty becomes `file`), so `100%.png` is served as
    `/cms/media/7/100.png`. Always use the `url` the API returns.
14. **Logout and sessions.** CMS logout removes only the CMS login from the HTTP session (and gives it a new id); it does
    not invalidate the session, so the host's own session data and login survive.
15. **Open-in-view.** The CMS builds every response (admin and public) inside its own read-only transaction, so it does
    not depend on `spring.jpa.open-in-view`, and a host may turn it off. (That setting keeps Hibernate's session open for
    the whole request, which lazy relations such as a `link` field would otherwise need; the CMS does not lean on it.
    Your own controllers that touch lazy relations still do.)
16. **`spring.messages.use-code-as-default-message=true`.** With this on, a missing messages key returns the key itself,
    which beats the CMS's own label fallbacks (the annotation value, the readable name), so the admin shows keys such as
    `BlogPost.title`. Leave it off or define every key (section 3.8).
17. **`aquila.cms.enabled=false` and `MediaAsset`.** `MediaAsset` (entity `CmsMediaAsset`) is registered for scanning by
    the CMS's auto-configuration. With the CMS switched off it is not scanned, so a host entity that references it (a
    `cover` field, say) fails Hibernate's startup. Keep the CMS on, or remove those references.
18. **Slugs and races.** The CMS checks slug uniqueness itself, trashed items included, but two simultaneous saves can
    race. Put a unique constraint on `slug` in your migration (section 3.5).
19. **Trash and restore** write `deleted_at` and `updated_at` with a direct update: they do not validate the item and
    the entity's `@PreUpdate` callbacks do not run for them (section 3.6).
20. **Associations typed with a replaceable base** (section 3.10) have these limits. An association typed with a
    concrete entity meets only the ones that say so: your own `orm.xml`, and a field typed with a replaced default.
    - **Hosts that set up JPA themselves are not supported**: your own `EntityManagerFactory`,
      `LocalContainerEntityManagerFactoryBean` or `PersistenceManagedTypes` bean, several persistence units, or
      Hibernate started by hand (`Configuration`, `MetadataSources`). Aquila passes its list through the Hibernate
      settings that Spring Boot prepares. What happens depends on whether your setup uses them:
      - **It doesn't**: Hibernate started by hand, or a factory made without Boot's `EntityManagerFactoryBuilder`. The
        list never arrives, so Hibernate refuses the field at startup: `org.hibernate.AnnotationException: Association
        'X.f' targets the type 'T' which is not an '@Entity' type`, where T is the base. (With Java assertions on,
        `-ea`, as in Maven tests, an `AssertionError` without a message comes first.) If it is for another database,
        with no such associations, Aquila changes nothing there.
      - **It does, with your own `PersistenceManagedTypes` bean.** Aquila treats an entity your list leaves out as one
        your filter dropped (3.10): it stays unmapped, and your list must keep exactly one entity for each base that
        something it lists points at. A list that keeps none of a base's entities is fine when nothing listed uses the
        base, as with a list made for a second database. An entity that you list but the entity scan does not see is
        not pointed at the live class, so its base-typed fields fail with the error above. If there is exactly one
        `PersistenceManagedTypes` bean, Aquila takes it as the main factory's list, even when you made it for a
        second database. With several, it reads the `@Primary` one, or else the one named `persistenceManagedTypes`,
        as Boot does; if neither exists it reads none.
      - **It does, with a factory made with Boot's `EntityManagerFactoryBuilder`.** The list arrives, but it was made
        from the entity scan and not from the classes you gave the factory. Where the two differ, startup may fail (the
        same error can then name the live class as T), or Hibernate may map an entity you left out, without an error.
        The same goes for a second factory made with the builder for another database: it receives the list too, so it
        may map the first database's entities, or fail.
    - **`hibernate.xml_mapping_enabled` must stay on** (it is by default), because the real targets reach Hibernate as XML.
    - **Not supported yet, each with its own startup error** (section 3.11): `Map`-valued associations to a base
      (`Map<String, AbstractPage>`), and associations to a base inside an `@Embeddable`.
    - **Generic fields are left to Hibernate.** A single `@ManyToOne T ref` on a generic mapped superclass, where a
      subclass binds `T` to a base, is not pointed at the live class and fails with the Hibernate error above. Declare the
      field with the base type itself.
    - **Annotate the field, not the getter.** Aquila reads association annotations on fields only, so a base-typed
      association annotated on its getter is not pointed at the live class and is not supported.
    - **Static metamodel classes** (`PageSeo_`, if you generate them) are made at compile time from the Java type, so
      they type the attribute with the base, not with the live class.
    - **Put every cascade in the JPA annotation.** If a base-typed field has both a non-empty JPA `cascade`
      (`@ManyToOne(cascade = ...)`) and Hibernate's deprecated `@Cascade`, the `@Cascade` value is lost, without an
      error: the generated XML carries the JPA cascades, and Hibernate writes those over `@Cascade`.
    - **Your own `orm.xml` is not read by Aquila's checks.** If it already sets `target-entity` for a field typed with an
      abstract `@MappedSuperclass` that is not a replaceable base, startup now fails with the "is typed with T, an
      abstract @MappedSuperclass" error (section 3.11). The same goes for a field typed with a replaced default: it
      fails with the "which has been replaced by" error, whatever your `orm.xml` points it at. Set `targetEntity` in
      the annotation instead.
    - **A field typed with a replaced default stops startup wherever it is**, in an entity, a mapped superclass or an
      `@Embeddable`, even an `@Embeddable` that no entity uses (section 3.11).
    - **`@DataJpaTest` does not load Aquila.** It starts only Spring's own JPA setup, so an entity with a base-typed field
      makes the test fail with the Hibernate error above (under Maven, the `AssertionError` without a message). Add
      `@ImportAutoConfiguration(AquilaCoreAutoConfiguration.class)` to the test class.
21. **Ticking a home page replaces your welcome page.** With `aquila-page`, a published page with "Home page?" ticked is
    served at `/` instead of `static/index.html`, so on a site whose Vue app lives there the app is no longer at `/`. A
    controller of yours on `/` still wins, and then the ticked page can't be seen at all (the `aquila-page` README, section 4).
22. **Page URLs follow your security rules.** A site that asks for a login everywhere has to open them itself
    (the `aquila-page` README, section 3).
23. **A select's stored value can leave the list** (`@CmsField(options = ...)`, section 15.4). The item can then be
    neither saved nor published until another value is chosen; it can still be unpublished or trashed. For a page this
    happens when its template is removed (the `aquila-page` README, section 8).
24. **Sidebar icons are blank**, those of modules' screens and the admin's own alike, and so are most in the rich text
    toolbar. This is a known fault; the labels, links and buttons are there.
25. **Lists of records** (`@CmsRecords`, section 3.12) have these limits.
    - **No filtering, sorting or searching** by what is inside a record. Use a content type of its own for things you want
      to look up.
    - **No setting for how many records** a list may hold. Bean Validation's `@Size(max = 10)` on the field counts the
      records, and the server checks it on every save, but the form doesn't show the limit.
    - **Each media file or link inside a record costs a query of its own** when the item is read. A list page of 20 posts
      with five images each in their records makes 100 of them, less the files that occur twice.
    - **A new record in the admin starts with empty values**, not with the defaults of the Java class:
      `private boolean visible = true` shows as unticked, and is saved so. The top-level fields of a new item do the same.
    - **An unread record can't be repaired in the admin's own editor**, only removed. Make the class fit the data again. (A
      module's editor could repair one whose class still exists, 15.3.)
    - **The draft is of the whole item.** A single record has no draft or history.

## 10. Spring concepts used

| Spring | What it is here |
|---|---|
| Bean, injection | A bean is an object that Spring creates and keeps, usually one of each class. A bean names the other beans it needs as constructor parameters, and Spring passes them in (injection). You declare a bean with `@Component` on the class, or with a `@Bean` method, in a `@Configuration` class, that returns it. When several beans fit, Spring picks the one marked `@Primary`. |
| `@SpringBootApplication` | Goes on the application's main class. It switches auto-configuration on, and makes Spring look for `@Component` and `@Configuration` classes in that class's package and below. |
| Starter + auto-configuration (`AquilaCmsAutoConfiguration`, listed in `META-INF/spring/...AutoConfiguration.imports`) | Adding the jar is enough; Boot reads that file and loads the module's configuration, if conditions hold. |
| `@ConditionalOnProperty`, `@ConditionalOnWebApplication` | Conditions on a configuration class: Boot skips it when one doesn't hold. The module switches on only in a web app and unless `aquila.cms.enabled=false`. |
| `@ConditionalOnMissingBean` | A condition too: the bean is made only if the application has none of that type. So a bean of your own takes the place of the module's. |
| `@Import` list in the auto-configuration | Explicit list of every module bean (no classpath scanning). |
| `@ConfigurationProperties` (`AquilaCmsProperties`) | Typed binding of `aquila.cms.*`: Spring reads the settings into a Java object. |
| Controller, Service, Repository | `@RestController` handles HTTP, services hold logic, repositories talk to the DB. |
| Spring Data repository interface | An interface; Spring generates the implementation (`findAll`, `save`, ...). |
| JPA entity (`@Entity`) | A class mapped to a table. Your content types are entities. |
| `@EntityScan`, `@EnableJpaRepositories` | Name the packages in which Spring looks for entities and for repositories, in place of the ones Boot would use. Most sites need neither (section 9, limit 5). |
| `@MappedSuperclass`, `@Embeddable` / `@Embedded` | `Model` shares `id` and the timestamps with every entity; `Publication` and `SoftDeletion` add columns to the entity that embeds them. |
| JPA metamodel + annotations (`@CmsType`, `@CmsField`) | The metamodel is the list of what Hibernate mapped. At startup the CMS reads the entities in it and builds an immutable descriptor per type. |
| `BeanWrapper` | Spring's reflection helper that sets fields through setters; the CMS fills entities with it. |
| Bean Validation (`@NotBlank`, `@Size`) + `Validator` | Rules on the field; the CMS runs them on every save and returns the violations as field errors. |
| `Specification` (Spring Data JPA) | A reusable WHERE clause; `SoftDeletable.notTrashed()` is one. The CMS builds its list queries from them. |
| Application events (`ItemPublished`, `@EventListener`) | The CMS announces a publish; any bean may listen, in the same transaction (15.5). |
| `DispatcherServlet` | The servlet at the front of Spring MVC: it receives the requests and passes each to the controller that handles it. |
| `HandlerMapping` | Spring MVC asks these beans in order "who handles this request?". `aquila-page` adds two: one for `/`, one for page URLs, after the site's routes. |
| Thymeleaf | Draws HTML on the server from a template file (section 14). |
| `MessageSource` | Looks up labels in `messages.properties` by key and locale. |
| `ManagedClassNameFilter` (`DefaultEntityFilter`) | Boot asks it "keep this entity class?" while building Hibernate's class list; it drops replaced `@DefaultEntity` classes. |
| Hibernate's `MetadataSourcesContributor` (`RetargetMetadataContributor`) | A hook Hibernate calls while it still collects its mappings; Aquila uses it to point associations typed with a replaceable base at the live class (3.10). |
| `SecurityFilterChain` and `@Order` | An ordered list of filters per URL pattern, which a request passes before it reaches a controller; the first chain whose matcher fits wins. The CMS chain matches `/cms/**` and sits first; the host's has no matcher and comes later. |
| `ProblemDetail` | Standard JSON error body (RFC 9457). |
| `@RestControllerAdvice(basePackages=...)` | Global error handling, limited to the CMS controllers so the host's errors are untouched. |
| Flyway | Versioned SQL migrations run at startup. |
| `@SpringBootTest` + failsafe (`*IT`) | Starts the whole app for a test; ITs run in `mvn verify`. |

## 11. Admin screen

The starter also serves a browser admin screen, so you do not have to call the admin API by hand. It is built into the
`aquila-cms` dependency: there is nothing to install and no Node needed on your side.

**URL and login.** Open `/cms/admin/` on your site (for the example site, <http://localhost:8080/cms/admin/>). Log in with
the username from `aquila.cms.admin.username` and the plain password you hashed for `aquila.cms.admin.password-hash` (section 5; the hash itself is never typed in). Opening a deep link such as
`/cms/admin/types/blog-post/items/12` while logged out sends you to the login page and brings you back after logging in. If your
session expires while you are working, a login window opens; after you log in, the save you were making is sent again
and nothing you typed is lost. The screen loads only from your own site: no CDN, web font or other outside request.
With `aquila.cms.enabled=false` the module's page handlers are not loaded, so the screen is not served as described
above. Only Boot's default static-resource mapping is left, which serves nothing but the exact file
`/cms/admin/index.html` (and not even that if the host turned that mapping off): `/cms/admin/` does not give the page,
and deep links such as `/cms/admin/types/blog-post/items/12` are not found (404, or an error page if your own catch-all error
handler intercepts it). The page
shows "The CMS is not enabled on this site." because its start-up call to the CMS API answers 404. If your own security
configuration guards `/cms/**`, that call is refused instead and the page shows an error rather than that message.

The screen is served by the module's own resource handlers, so it works even when the host sets
`spring.web.resources.add-mappings=false` or a custom `spring.mvc.static-path-pattern`.

**Screens** (the sidebar has one entry per content type, using its plural label in alphabetical order, then Media, then the
screens that modules add, such as "Templates" from `aquila-page`). There
is no content-type builder: types are Java entities (section 3), so a new type or field appears after a redeploy.

- **List** (`/cms/admin/types/{apiId}`): the items of one type in a table, 25 per page, with the paging, sorting,
  searching and filtering done in the database.
  - *Columns:* the title, then the `listed` fields in field order, then Status (for a `Publishable` type, with a "changes
    pending" badge) and Updated. A link column shows the target's title, a media column a small thumbnail, tags are
    joined. Click a column header to sort (a link column sorts by the target's title). Default sort is
    `@CmsType(defaultSort)`, else most recently updated first.
  - *Search box:* case-insensitive "contains" over the title and the `searchable` fields.
  - *Filters:* a status filter (All, then Draft and Published for a `Publishable` type and Trashed for a
    `SoftDeletable` one; a type with neither has none), plus a dropdown for each
    `filterable` field (enum constants, yes / no, or linked items).
  - *Bulk actions* on the ticked rows: **Publish** (each item on its own, so pending edits go live) and **Delete**. They
    ask for confirmation, run per item, and report each failure with its reason ("3 published, 1 failed: Plan 4 notes:
    title is required"). In the Trashed view the actions are **Restore** and **Delete permanently**.
  - "New" opens the editor.
- **Edit page** (`/cms/admin/types/{apiId}/items/{id}`, and `.../new`): a form generated from the type's fields in field
  order (text, long text, rich text, number, boolean, date, date and time, select, tags, one media file, a list of media
  files, a link and a list of links, which are searchable pickers, and lists of records, below). An extension's fields
  form their own section after the type's, headed by its label. The server is the only validator: errors it returns
  appear under the field they belong to. A side panel holds what the capabilities add: slug, status, published date and
  the Publish / Unpublish / Discard buttons (`Publishable`), Move to trash / Restore / Delete permanently
  (`SoftDeletable`), and the created and updated dates. Leaving the editor with unsaved changes (sidebar, back button,
  closing the tab) asks first, and Publish stays disabled until the changes are saved.
  - *A list of records* (3.12) is a column of cards, one per record, each with a form of its own. The card's heading is the
    record's label and its first text, and clicking it opens or closes the card; a list of more than three starts closed.
    **Add** appends a record (in a mixed list it is a menu of the kinds). Move a record with the arrow buttons or by dragging
    its handle, and remove it with the cross. After a refused save the message is beside the field in its card, which opens.
    A record that the code can't read says why and can only be removed.
- **Media** (`/cms/admin/media`): upload JPEG, PNG, WebP, GIF, SVG or PDF files, edit alt text, and see what uses a
  file ("Used by": fields, rich text, lists of records and pending edits, each with its type, title and a link to the
  editor). A file that is in use cannot be deleted (Delete is disabled; the API answers 409). The same picker is used
  by media fields and by images in rich text.

**The trash.** For a `SoftDeletable` type, Delete moves an item to the trash: it is hidden from the list unless you choose
the Trashed filter, it is not in the public API, and it keeps its slug. In the Trashed view you can Restore it or Delete
it permanently. A permanent delete is refused with the reason ("Can't delete Hello world: 3 comments refer to it.") while
anything refers to the item. For a type without a trash, Delete is permanent straight away, with the same rule.

**Drafts of published items.** Editing a published item never changes the live site until you say so:

- **Save** stores your edits as a draft next to the live version. The public API keeps serving the live version, and
  the editor shows "Published, with unpublished changes".
- **Publish** makes the draft the live version.
- **Discard changes** throws the draft away and goes back to the live version (it asks you to confirm).
- **Unpublish** takes the item off the public API and keeps the latest edits as an ordinary draft.

For an item that was never published, Save just saves it, and Publish makes it public. Publishing is refused with
a message on the field if a value fails validation. A type that is not `Publishable` has just Save.

**The rich text editor only offers what the server keeps.** Its toolbar and its paste handling are limited to the
sanitiser's allowlist (section 9, "Rich text"): headings 2 to 4, bold, italic, underline, strikethrough, links, bullet and numbered lists,
quotes, code, horizontal rule and images from the media library. Other formatting, including pasted styles and images from
other websites, is dropped as you paste, so what you see is what is saved. The server still cleans every save, so the
API cannot be used to bypass the allowlist. A test fails if the editor's list and the server's list drift apart.

## 12. Working on the admin app

The admin screen lives in `aquila-cms/admin` (Vue 3, Vite, Nuxt UI), beside the CMS's Java code in `aquila-cms/src`. Maven builds it into the `aquila-cms` jar, and the CMS serves it at `/cms/admin/` (any path under it without a file extension returns `index.html`, so Vue Router deep links work). You do not need Node installed: the Maven build downloads its own copy into `aquila-cms/target`.

Build and test everything from the repository root with `mvn install`. To run the CMS's tests on their own, use `mvn -pl aquila-cms -am verify`. After one full build, `-DskipFrontend` leaves the admin app and the client alone, for a quick Java-only run (for example `mvn -pl aquila-cms verify -DskipFrontend`); don't combine it with `clean`, which deletes the built admin app.

For day-to-day front end work, use the Vite dev server (hot reload) in front of a running example site:

1. Start the example site, which listens on port 8080: `mvn -pl example-site spring-boot:run`.
2. In another terminal, `cd aquila-cms/admin`, run `npm ci` once, then `npm run dev`.
3. Open <http://localhost:5173/cms/admin/>. Vite proxies `/cms/api` and `/cms/media` to `http://localhost:8080`, so <http://localhost:5173/cms/api/admin/config> returns the site's name (and its modules' `plugins`). The login cookie works because the browser only talks to port 5173. Modules' screens (15.3) are missing there, because Vite does not proxy `/cms/admin/plugins`; look at those on port 8080.

Other scripts: `npm run build` (type-check plus production build into `target/classes/META-INF/resources/cms/admin`), `npm test` (Vitest).

## 13. Working on the example site's front end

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

## 14. Pages (`aquila-page`)

`aquila-page` is a module on top of the CMS, in a repository of its own. A content manager creates a page in the
admin, picks a template that you wrote, publishes it, and visitors see it at `/{slug}`, drawn on the server with
Thymeleaf (a library that fills in HTML templates). How to install and use it is in that repository's `README.md`; the
demo site (the `aquila-demo` repository) uses it.

## 15. Writing a module

A module is a jar that builds on the CMS, and that a site adds as a dependency. It lives in a repository of its
own and builds against the installed platform: its `pom.xml` names `aquila-cms-parent` as its parent with an empty
`<relativePath/>`, so Maven takes the parent from `~/.m2`, where `mvn install` in this repository puts it. `aquila-page`
(its own repository) is a complete one to copy from. The CMS and `aquila-core` offer five mechanisms: replaceable and extendable entities (3.9, 3.10), and the
four in 15.2 to 15.5. None of them knows about pages.

### 15.1 The auto-configuration

A module's entry point is its auto-configuration, a class that declares the module's beans and that Spring Boot loads by
itself when the jar is on the classpath. Boot finds it through a text file in the jar,
`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, which holds the class's full name:

```java
@AutoConfiguration(after = AquilaCmsAutoConfiguration.class,
        before = {HibernateJpaAutoConfiguration.class, DataJpaRepositoriesAutoConfiguration.class})
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnProperty(prefix = "aquila.cms", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(prefix = "my.module", name = "enabled", havingValue = "true", matchIfMissing = true)
@AutoConfigurationPackage(basePackages = "com.example.mymodule")   // where the module's entities are
@Import({ThingController.class, ThingOptions.class})               // its beans, listed one by one
public class MyModuleAutoConfiguration {

    @Bean
    static ModuleMigrations myModuleMigrations() { return new ModuleMigrations("my-module"); }   // 15.2

    @Bean
    AdminPlugin myModuleAdminPlugin() { return new AdminPlugin("my-module"); }                   // 15.3
}
```

- **`before` Hibernate**, because the entity package has to be on the list before Hibernate reads it.
- **The conditions repeat the CMS's own** (a servlet web application, `aquila.cms.enabled`), because the module's beans
  need the CMS's. The second property is the module's own switch.
- **Give entities a prefixed name** (`@Entity(name = "MyModuleThing")`), so they can't clash with a site's own class.
- **List the record classes of a mixed list** (3.12) in a `CmsRecordClasses` bean, because a module's package is not scanned
  for them. Their names are shared with the site's, so pin them with a prefix too: `@CmsRecord(name = "my-module-price")`.

### 15.2 Shipping migrations: `ModuleMigrations`

Declare the bean above and put the files here, one folder per database:

```
src/main/resources/db/my-module/h2/V1__things.sql
src/main/resources/db/my-module/postgresql/V1__things.sql
```

- **The name** is lower-case letters, digits and hyphens, and not `cms`, which is reserved. It names the
  folder and the history table: `my-module` has `my_module_flyway_history` (upper case on H2). Every module has its own
  history, so each starts at V1. Don't change the name after a release: every migration would run again.
- **The order at startup:** the site's own Flyway, the CMS's migrations, the modules' in order of their names, and then
  Hibernate, which may check that the tables are there. So a module's migration may refer to the CMS's `cms_*` tables.
  Don't give it a foreign key to a replaceable entity's table (3.10).
- **Prefer a `static` `@Bean` method.** The bean is needed before Hibernate, and Spring can call a static method
  without first creating the configuration class around it. A non-static method works too, unless that class itself
  needs Hibernate (it takes an `EntityManagerFactory` or a repository): Hibernate would wait for the migrations, and
  the migrations for that class. Startup stops and says so.
- **A site without such a module is untouched**: nothing extra runs and the startup order stays as it was.

| Startup error (shortened) | Meaning and fix |
|---|---|
| `ModuleMigrations has the name "N"; use only lower-case letters, digits and hyphens` | Rename it. |
| `ModuleMigrations has the name "cms", which is reserved` | Its history table would be the CMS's own. Choose another. |
| `Two ModuleMigrations beans have the name "N", so they would share a folder and a history table` | Give each module its own name, or remove the second bean. |
| `A ModuleMigrations bean is declared by a non-static @Bean method in "C", which needs Hibernate` | Declare that method `static`. |
| `Module "N" declares ModuleMigrations, but there are no .sql files in L` | The folder for this database is missing or empty. All modules are checked before the first module's migrations run. |
| `The migrations of module "N" failed (files in L, history table H)` | Flyway's own error, below it, says which file and why. Never edit a migration that has run; add a new one. A file whose name Flyway can't read is reported here too, such as `V1_init.sql`, which needs two underscores: `V1__init.sql`. |
| `The migrations of ModuleMigrations [...] support PostgreSQL and H2, but this database is D` | Section 8. |

### 15.3 Shipping admin screens and field editors: `AdminPlugin`

A module can add its own screens to the admin, and replace the editor of a field, with components written in Vue and built
separately. The admin app loads the module's script when it starts, and the script registers them.

**The files** go in the jar at a fixed place, named after the `AdminPlugin` bean:

```
META-INF/resources/cms/admin/plugins/my-module/plugin.js
META-INF/resources/cms/admin/plugins/my-module/plugin.css      (only if you have styles of your own)
```

- **The bean decides**, not the files: a module that is switched off is still on the classpath, but it declares no bean,
  so its screens are not offered.
- **A bean without a `plugin.js` stops startup**: `The admin plugin "N" has no script at ... on the classpath`. So does
  a name with other characters than lower-case letters, digits and hyphens.
- **`GET /cms/api/admin/config` lists the files** in its `plugins`, in order of module name, each stylesheet before its
  script. The app loads them before it shows anything, so a link straight to a module's screen works, also when you have
  to log in first.

**The script** registers its screens on `window.AquilaAdmin`:

```ts
import ThingsScreen from './ThingsScreen.vue'

window.AquilaAdmin.registerScreen({
  path: 'my-module/things',             // /cms/admin/my-module/things
  label: 'Things',
  icon: 'i-lucide-box',
  component: ThingsScreen,
})
```

| Member of `window.AquilaAdmin` | What it is |
|---|---|
| `version` | The version of this interface, `2`. Version 2 only added to version 1, so an older bundle still works. A bundle that needs the new parts checks `AquilaAdmin.version >= 2` first. |
| `vue` | The admin app's own Vue. Your bundle runs on this one, not on a copy. |
| `api(method, path, body?)` | The admin's own API function, for paths below `/cms/api/admin`. It uses the logged-in session, sends the CSRF token and asks for a new login when the session has expired. It returns the JSON and throws on an error. For the CMS's own endpoints the message is in the error's `detail`; for yours, see "Error answers" below. |
| `registerScreen({ path, label, icon?, component })` | Adds a route inside the admin's layout and an item in the sidebar, after "Media". |
| `registerFieldEditor(typeApiId, fieldPath, def)` | Since version 2. Replaces the editor of one field of one content type (below). |
| `components` | Since version 2. `EntryForm`, the form for a list of fields, and `RepeaterField`, the default editor of a list of records (3.12), to use inside your own editor. |
| `records` | Since version 2. Helpers for records: `emptyRecord` makes a new one, `recordToRequest` turns one into what the API expects, `recordSummary` gives a few words for a heading, `newRecordId` an id. |

- **Refused paths.** A path that starts with a slash, that another screen has, or that matches one of the admin's own
  routes (`media`, `types/anything`; case doesn't matter) is not added, and the browser's console says so.
- **A broken bundle doesn't take the admin down.** A file that can't be loaded, or a script that throws, is reported in
  the console, and the app goes on without it.
- **These components** can be used by name in your templates, with no import: `UTable`, `UCard`, `UBadge`, `UButton`,
  `UAlert` and, since version 2, `UModal`, `UDropdownMenu`, `UFormField`, `UInput`, `USelect` and `UIcon`
  ([Nuxt UI](https://ui.nuxt.com)'s).
- **Ship your own stylesheet for anything else.** The admin's Tailwind classes are not part of the interface: a class
  works only if the admin happens to use it itself. A `<style scoped>` in your component is enough; Vite writes it to
  `plugin.css`.
- **The server side** is an ordinary `@RestController` of yours under `/cms/api/admin/...`. The CMS's security covers
  every URL there, so it needs a logged-in admin without a word from you.
- **Error answers.** The CMS's error handler covers only the CMS's own controllers. What yours throw becomes Spring
  Boot's default error JSON (`timestamp`, `status`, `error`, `path`), which has **no `detail`**, so the error that
  `api()` throws then holds only the HTTP status text ("Not Found") there. To give a message, answer with a `ProblemDetail`
  yourself, from an `@ExceptionHandler` method in your controller: Spring calls it when another method of that controller
  throws the exception it names, and sends what it returns.

**An editor for one field.** The admin draws each field with the editor of its kind. `registerFieldEditor` replaces that for
one field, for example to add something to the list of an author's links:

```ts
import LinksEditor from './LinksEditor.vue'

window.AquilaAdmin.registerFieldEditor('author', 'links', {
  component: LinksEditor,
  empty: () => [],                     // the value for a new item
})
```

```vue
<script setup lang="ts">
import type { FieldEditorProps, RecordValue } from '../plugin-api'

const props = defineProps<FieldEditorProps<RecordValue[]>>()
const emit = defineEmits<{ 'update:modelValue': [value: RecordValue[]] }>()
const { RepeaterField } = window.AquilaAdmin.components
</script>

<template>
  <div>
    <p>{{ modelValue.length }} links. The first one is shown beside the name.</p>
    <RepeaterField v-bind="props" @update:model-value="emit('update:modelValue', $event)" />
  </div>
</template>
```

- **The path** is the field's name or, for a field inside records, the names on the way to it: `sections.links` is the
  `links` field of every record in `sections`, and the list around it keeps the default editor. It names no record class; in
  a mixed list the editor reads that from `record._type`. A path that matches no field does nothing, without a message. A
  second editor for the same field is refused, and the console says so.
- **An editor reports a change** by emitting `update:modelValue` with the whole new value. It never changes a prop.
- **It declares all of these props**, also those it has no use for. Vue writes an undeclared one into the page as an HTML
  attribute.

| Prop | What it is |
|---|---|
| `field` | The field's description: `key`, `label`, `type`, `required`, `options` and so on. |
| `modelValue` | The value, in the shape the admin API gives (media and links as objects). |
| `error` | The message about the field itself. The form already shows it. |
| `errors` | The messages about something inside the value, by path: `[1].url`. The editor shows these. |
| `records` | The type's record classes, by name. |
| `form` | The current values of the whole item, also inside a record, for an editor that depends on another field. Read-only. |
| `record` | The record the field is in, with its `_type` and `_id`; absent at the top level. Read-only. |

- **Wrapping `RepeaterField`:** hand it your own props, and pass its `update:modelValue` on as your own, as above. Without
  that, nothing the user does in the list reaches the form. It finds the editors registered inside its records by itself.
- **Drawing the records yourself**, with `EntryForm` for the fields of each: give `EntryForm` your `records` and `form`, the
  record as both `modelValue` and `record`, and the content type and path you registered for as `typeApiId` and `path`. Give
  `emptyRecord` the same two, `emptyRecord(type, { typeApiId: 'post', path: 'sections' })`. Without them nothing fails,
  but the editors registered for fields inside those records are passed over: the form draws the default ones, and a new
  record gets the default empty values. `EntryFormProps` in `plugin-api.d.ts` describes all its props. The others are:
  - `fields`, the `fields` of the record's class (`records[record._type]`), and `sections`, which of them to show and in what
    order: `[{ label: null, keys: ['label', 'url'] }]`;
  - `errors` and `nested`, the messages. Without them the form shows none. Your own `errors` prop covers the whole list, so
    split it per record: `[1].url` belongs to the second record, whose form gets `errors: { url: '...' }`. What lies deeper
    goes in `nested`, by field and then by the rest of the path: `[1].links[0].url` becomes
    `nested: { links: { '[0].url': '...' } }`. A key that is only `[1]` is about the record itself, and you show that one.
- **`toRequest`** in the definition converts the value for the API when the item is saved. Leave it out when your editor
  keeps the shape it was given: the conversion of the field's kind is then used (media and links to ids, at every depth).
- **Keep a record with `_unknown`** in the list exactly as it is, or leave it out to remove it. The server could not read it
  (3.12), and keeps the stored one only if nothing in it has changed. Don't count on it to notice an accidental change:
  - without a `_reason` the class is gone, and a changed record is refused;
  - with a `_reason` a changed record is read as an ordinary one. If every value now fits, it is accepted, and values that
    the class has no field for are dropped; if not, it is refused with the usual messages. So your editor can repair such a
    record on purpose.

**The build** is Vite's library mode. The essentials of `vite.config.ts` (a working one is `admin/` in the `aquila-page` repository):

```ts
build: {
  outDir: '../target/classes/META-INF/resources/cms/admin/plugins/my-module',
  emptyOutDir: true,
  lib: {
    entry: 'src/main.ts',
    formats: ['iife'],                  // one classic script, wrapped in a function
    name: 'MyModuleAdmin',
    fileName: () => 'plugin.js',
    cssFileName: 'plugin',
  },
  rolldownOptions: {
    external: ['vue'],                  // leave Vue out ...
    output: { globals: { vue: 'AquilaAdmin.vue' } },   // ... and use the admin's
  },
},
```

- **Types.** `aquila-cms/admin/plugin-api.d.ts` describes `window.AquilaAdmin`. A module outside this
  repository copies that file into its own project, for example next to `src/`, and lists the copy in the `include` of
  its `tsconfig.json`. Copy it again when `version` changes. `aquila-page` does exactly this.
- **Maven** builds it in the `generate-resources` phase (see `pom.xml` in the `aquila-page` repository), so before any test starts the
  application, which would otherwise stop at the missing script.
- **Keep the source outside `aquila-cms/admin`.** Inside it, the admin's Tailwind build would see your classes and
  generate them, and they would seem to work.

### 15.4 A select whose choices come from code: `@CmsField(options = ...)`

An enum is the simple way to a dropdown (3.4). When the choices are only known at run time, as the page templates are,
keep the field a `String` and name a bean that lists them.

```java
@CmsField(options = CountryOptions.class)
@Column(length = 2)
private String country;                              // the row stores the key, "NL"

@Component
public class CountryOptions implements CmsOptions {
    @Override
    public Map<String, String> options() {           // value to label, in display order
        Map<String, String> countries = new LinkedHashMap<>();
        countries.put("NL", "Netherlands");
        countries.put("BE", "Belgium");
        return countries;
    }
}
```

- **Any site can use this**, not only a module.
- **The list is asked for on every request** and never cached, so it may change while the site runs. Use a
  `LinkedHashMap`: `Map.of` has no order.
- **The labels are yours**: the messages file is not consulted. (`PageTemplate.<key>` works because `aquila-page` looks
  it up itself.)
- **The server checks the value** and answers "must be one of: NL, BE" on the field. It checks on save and on
  publish, so an item whose stored value has left the list needs another value first. **Unpublish doesn't check it**, so
  such an item can always be taken offline.
- **Declare exactly one bean of the class** (or mark one `@Primary`). Startup checks it.

The startup errors are in 3.11.

### 15.5 Reacting when an item goes live: `ItemPublished`

The CMS announces each publish with a Spring event: an object that Spring passes to every bean method that listens for its
type.

```java
@Component
public class PublishLog {

    @EventListener                                   // called because the parameter is an ItemPublished
    public void published(ItemPublished event) {
        if (event.entity() instanceof BlogPost post) {
            // event.type() is the content type, post is the entity as it is now live
        }
    }
}
```

- **When:** a draft goes live, or an unpublished edit of a published item is applied by Publish. Publishing an item with
  nothing to publish announces nothing, and neither does saving, unpublishing, trashing or restoring.
- **It runs inside the publishing transaction**, before the publish is committed. What the listener writes is saved
  together with the publish, and if it throws, the publish is undone. So don't send mail from it: the publish may still
  fail. For that, use Spring's `@TransactionalEventListener`, which waits for the commit.
- **Changing an entity in it** needs no `save()`: Hibernate writes a changed entity at the end of the transaction. The
  CMS's own checks (the choices of a select, for example) no longer run on such a change. Hibernate's do: it validates
  the whole changed entity, and an old row that breaks a rule stops the publish. `aquila-page`'s `HomePageKeeper` uses
  an `UPDATE` statement for the other pages for that reason.

**A rule that spans items** ("only one page may be the home page") has to reach unpublished edits too, or publishing an
old edit later brings the old value back. `RevisionService.setInPending(type, field, value, itemIds)` does that:

```java
revisions.setInPending(event.type(), "homePage", false, idsOfTheOtherPages);
```

- **Change the live rows first.** An edit that afterwards no longer differs from its live row is deleted, so the item
  doesn't show "unpublished changes" that aren't there.
- **Only the given items' edits** are touched, and only if they hold the field. Items without an unpublished edit are
  skipped.
- **For simple fields only.** It doesn't validate the value and doesn't update the "used by" records, so don't use it
  for media, links, rich text or lists of records.
