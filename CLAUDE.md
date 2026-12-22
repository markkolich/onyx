# CLAUDE.md

This file provides guidance to Claude Code when working with this repository.

## Project Overview

Onyx is a self-hosted web interface for AWS S3 file management. It stores files in S3 and metadata in DynamoDB, with embedded Solr for full-text search. Built for Java 25, deploys as a single fat JAR.

## Build & Run Commands

```bash
# Build the project (outputs to dist/onyx-0.1-runnable.jar)
mvn package

# Run locally (requires ~/.config/onyx/onyx-dev.conf or specify config path)
java -Dconfig.file=~/.config/onyx/onyx-dev.conf -jar dist/onyx-0.1-runnable.jar

# Run tests only
mvn test

# Clean build
mvn clean package
```

## Architecture

### Key Technologies
- **Java 25** with Jetty 12.1.15 web server
- **Curacao 9.1.0** - lightweight web framework (the version comes from `kolich-parent`); `curacao-freemarker` provides the FreeMarker rendering stack (`FreeMarkerContent`, `Utf8TextEntity`, `AbstractFreeMarkerContentRenderer`, `AbstractFreeMarkerContentResponseMapper`) and `curacao.util.http.CookieBaker`
- **AWS SDK v2** - S3, DynamoDB, SNS
- **Apache Solr 10.1.0** - embedded search
- **FreeMarker** - HTML templating. Start every `FreeMarkerContent` from `onyx.components.freemarker.OnyxFreeMarkerContent` (not curacao's `new FreeMarkerContent.Builder(...)`): `newHtmlBuilder(...)` and `newXmlBuilder(...)` add `HtmlMinifier` + `HtmlCompressor`; `newBuilder(template, mediaType[, status])` adds no transformers (e.g. robots.txt). The current session goes in the `session` template attribute (`FreeMarkerContentRenderer.SESSION_ATTR`)
- **Quartz** - scheduled jobs

### Directory Structure
```
src/main/java/onyx/
├── Application.java          # Entry point, Jetty server setup
├── controllers/
│   ├── api/                  # REST API endpoints (/api/v1/*)
│   └── *.java                # Web UI controllers (FreeMarker views)
├── components/
│   ├── aws/                  # AWS SDK wrappers (S3, DynamoDB, SNS)
│   ├── storage/              # ResourceManager, AssetManager, CacheManager
│   ├── search/               # Solr integration
│   └── authentication/       # Session, user auth, 2FA
├── entities/                 # Data models (Resource, etc.)
└── exceptions/               # Custom exception types

src/main/webapp/
├── static/                   # CSS, JS, images (Gulp build pipeline)
└── templates/                # FreeMarker .ftl templates

src/main/resources/
├── application.conf          # Default HOCON configuration
└── logback.xml               # Logging config
```

### Key Patterns
- **Presigned URLs**: File uploads/downloads go directly to S3, bypassing the web server
- **Resource entity**: Central model with `path` (hash key) and `parent` (range key) in DynamoDB
- **Visibility model**: Resources are PUBLIC or PRIVATE; private requires authentication
- **Async thread pools**: Separate pools for resources, cache, and assets
- **API records**: the API's requests (`onyx.entities.api.request.v1`) and responses (`onyx.entities.api.response.v1`)
  are records. A component's name is its JSON field name, with no `@JsonProperty`, so renaming a component renames
  the field on the wire (`ApiWireFormatTest` pins them). Checks go in the compact constructor, which runs however the
  record is built, Jackson included. Code builds one with `new X(...)`. A static factory (`of(...)`) or nested
  `Builder` is added only where it does work the constructor doesn't: normalising, defaulting, taking fewer
  arguments, or naming many same-typed components a positional call could swap. None of the API's records needs
  one now; Checkstyle's 8-parameter limit doesn't apply to a record's canonical constructor, so the 9-component
  `MetadataResponse` is built with `new` too. A record never knows or imports the type it is built from: the call
  site does the mapping, and a mapping more than one controller needs is a static helper in a `*Utils` class
  (`ResourceResponseUtils.toResourceResponse(resource, session)`, which also decides what of a resource its caller
  may see). A call site builds the record into a `final` local named for what happened (`created`, `error`) before
  putting it in a `ResponseEntity`, never inside `.body(...)`. A record has no `getX()` method, which Jackson
  would write as a property. The two records in
  `request.v1.webauthn` are not request bodies: they're passkey challenges, signed as JSON into the `requestId` that
  begin returns and read back by finish, so a change to their JSON breaks a challenge begun before a deploy
- **API requests**: a controller argument annotated `@RequestBody` of a request record is bound by its
  `onyx.mappers.request.api.<Record>Mapper`, a `@Mapper` extending `AbstractApiRequestBodyMapper` that passes only the
  record's class and the `ObjectMapper`. Malformed JSON, a body the compact constructor refuses, or the literal
  `null` is an `ApiBadRequestException` (400) whose message gives the reason (the constructor's message, the
  field with the wrong type, or the parser's message), never a Java class name. Each such route also lists
  `filters = JsonContentTypeFilter.class` (`onyx.filters`) on its `@Route`, which refuses a request whose
  Content-Type isn't `application/json` (any charset) with a 415 before the body is read: a form on another site
  can't send that type, so the route can't be forged cross-site with the user's cookie. It goes on the route, not
  on `AbstractOnyxApiController`, since most API routes take no body and the passkey finish routes take form
  fields. `JsonContentTypeFilterTest` fails if a route that takes a request record leaves it out
- **API responses**: each response record is plain data, implementing only the marker
  `onyx.entities.api.response.ApiResponse`, and knows nothing of HTTP or of Jackson's
  `ObjectMapper`. A controller returns one as is for a 200, which `OnyxApiResponseMapper` writes; for another status
  or headers it returns a Curacao `ResponseEntity`, which `ResponseEntityMapper` writes, e.g.
  `ResponseEntity.status(SC_CREATED).header(LOCATION, url).body(response)`, as `File.uploadFile` does. A route whose
  status is part of its contract (the 201s) is declared `ResponseEntity<T>`, so returning the data unwrapped doesn't
  compile. Curacao neither renders nor completes a `null` result: only a route that completes the response itself
  may return `null` (a `void` route, or a path like `Session.doLogin`'s, which redirects and completes the context);
  any other `null` hangs the request until the async timeout. Both mappers extend curacao-jackson's
  `AbstractJacksonReturnTypeMapper`, given the one `ObjectMapper` from `OnyxJacksonObjectMapper`, and need nothing
  but that constructor
- **API errors**: `OnyxApiExceptionResponseMapper` extends curacao-jackson's `AbstractJacksonExceptionMapper`, which
  sends an `OnyxApiException` (a `CuracaoException.WithStatus`) with the exception's own status and headers. The
  mapper gives only the body, an `ApiErrorResponse`, from `toError(...)`. If that throws or returns `null`, Curacao
  logs an ERROR and sends the exception's status and headers without a body
- **Error pages**: every HTML error page is the one template `templates/errors/error.ftl`, showing the status and its
  reason phrase and a link to log in. A mapper builds it with `ErrorPageHelper.newErrorPage(status)`
  (`onyx.mappers.response.exceptions.helpers`), which knows RFC 9110's reason phrase for the common 4xx and 5xx
  statuses; any other status gets the page with the status alone. A missing reason goes in its map, not in a new
  template. Each mapper in `onyx.mappers.response.exceptions` picks the status: 404 for a path no route matches
  (`PathNotFoundException`, `/api/` paths included) or Onyx's `ResourceNotFoundException`, 403 for Onyx's
  `ResourceForbiddenException`, 502 (`SdkExceptionResponseMapper`) for any AWS SDK error (`SdkException`, the SDK's
  root: a service error or a call AWS never answered), 503 (`ServiceUnavailableExceptionResponseMapper`) when Curacao
  can't take a request (shutting down, or its queue is full), and 500 for everything else:
  `CuracaoExceptionResponseMapper` for any other `CuracaoException.WithStatus` Curacao raises itself (a 405, 501, or
  its 400, 413 and 415, all sent as a 500 without their own headers), and `ThrowableResponseMapper` for any other
  uncaught exception, a timeout included. A mapper for a more specific type always wins, so `OnyxApiException` stays
  JSON and the 500 page only gets what nothing else takes. Since Onyx has a mapper for `Throwable`, none of Curacao's
  built-in exception mappers runs

## Configuration

Uses HOCON (Lightbend/Typesafe Config). Key config sections:
- `onyx.session` - auth settings, user credentials (bcrypt hashed)
- `onyx.aws` - credentials, S3 bucket, DynamoDB table
- `onyx.search` - Solr configuration
- `onyx.cache` - local file caching

## Code Style

- Checkstyle and PMD are enforced; the rules come from `kolich-build-config`, loaded off the
  plugin classpath and wired up in the `kolich-parent` POM rather than kept in this repo
- The style those rules enforce, and the parts of it no rule can check, are written down in
  `CODESTYLE.md` at the root of `kolich-parent`; read it before writing new code
- Compiler warnings treated as errors (`-Werror`)
- All code must pass `mvn package` which runs checkstyle, PMD, and duplicate-finder

## Testing

- JUnit 6 + Mockito
- Tests in `src/test/java/`
- Run with `mvn test`
- Tests run in `America/Los_Angeles` timezone

## Frontend Build

The static assets use a Gulp 5 pipeline managed by `frontend-maven-plugin` 2.0.2:
- Source: `src/main/webapp/static/`
- Built automatically during `mvn package` via `frontend-maven-plugin`
- Node v24.24.0 / npm 11.21.3 installed locally by Maven into `src/main/webapp/static/node/`
- Output: `build/app.{css,js}` (concatenated), `release/app.min.{css,js}` (minified + bannered)

### Gulp tasks
- `release` — full production build (clean → concat → minify → banner)
- `dev` — concat only (no minify) + watch for CSS/JS changes
- `eslint-js` — lint `js/onyx/**/*.js` via ESLint 10 (config: `eslint.config.js`)

### CSS pipeline
Concatenated in order: Font Awesome (vendor + bundled webfonts), Magnific Popup, Nunito font, SB Admin 2 (light + dark themes) → minified with `gulp-clean-css`.

### JS pipeline
Concatenated in order: jQuery, jQuery UI Widget, Bootstrap bundle, jQuery File Upload (core + process + validate), copy-to-clipboard, jQuery Easing, Magnific Popup, Keypress, Underscore, marked, DOMPurify, SB Admin 2, then onyx app sources → minified with `gulp-terser`.

### Onyx app JS sources (`js/onyx/`)
- `onyx.js` — core namespace/utilities
- `app/app.js` — main app init
- `app/file.js` — file operations
- `app/directory.js` — directory operations
- `app/shortlink.js` — short link generation
- `app/previewer.js` — file preview
- `app/webauthn.js` — WebAuthn / passkey support
- `app/widgets/dark-mode.js` — dark mode toggle
- `app/widgets/markdown.js` — Markdown rendering (marked + DOMPurify)
- `app/widgets/keyboard.js` — keyboard shortcuts

### Vendor libraries (`vendor/`)
Bootstrap, Chart.js, DataTables, DOMPurify, Font Awesome Free, jQuery, jQuery Easing, jQuery File Upload, jQuery UI Widget, Keypress, Magnific Popup, marked, Underscore
