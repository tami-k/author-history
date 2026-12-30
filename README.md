# Author history

One GET endpoint that combines an author's `about` text and the titles of all their articles from the
[HackerRank mock API](https://jsonmock.hackerrank.com/api/articles).

```
GET /authors/{author}/history
["about text", "first title", "second title"]
```

> **Warning: escape the results before displaying them.** The `about` text and titles are returned exactly as
> HackerRank sends them. They can contain HTML, including scripts. Putting them into a web page without
> escaping or sanitizing them exposes your users to cross-site scripting (XSS).

## Run

```bash
./gradlew bootRun
```

- API documentation: http://localhost:8080/swagger-ui.html (OpenAPI JSON at `/v3/api-docs`)
- Tests: `./gradlew test`. This includes end-to-end tests, which send real HTTP requests to the running application
  and replace only HackerRank with a stub.
- Mutation tests: `./gradlew pitest`, report in `build/reports/pitest/index.html`

### Docker

The image is built in two steps: one compiles the application with a JDK, the other runs it with only a JRE and as a
non-root user. Tests are not part of the image build.

```bash
docker build -t author-history .
```

```bash
docker run --rm --stop-timeout 25 -p 8080:8080 author-history
```

**Graceful shutdown:** on `docker stop`, the application refuses new requests and lets running ones finish, for up to
20 seconds (`spring.lifecycle.timeout-per-shutdown-phase`). `--stop-timeout 25` makes Docker wait 25 seconds before it
kills the container. Without it, Docker waits only 10 seconds, which still covers our 8 s overall deadline.

## Errors

Errors are returned as `application/problem+json`. Causes are logged, not sent to the caller. The exception is a
malformed or too long URL: Tomcat rejects it before it reaches our code, with a plain HTML page and a 4xx status.

| Status | Meaning |
|---|---|
| 400 | The author is blank |
| 500 | Unexpected error |
| 502 | HackerRank is unavailable even after retries, or sent a response we cannot use |
| 503 | This service is temporarily unavailable, for example while shutting down |
| 504 | The history was not complete before our overall deadline |

## Resilience

All values are in `application.properties`.

| Setting | Value | Applies to |
|---|---|---|
| Connect timeout | 1 s | One attempt |
| Read timeout | 2 s | One attempt, up to the last byte of the body |
| Retries | 2, with exponential backoff | One call |
| Backoff | Starts at 400 ms, doubles each time, plus jitter | One call |
| Overall deadline | 8 s | The whole request: all pages, retries and time spent queueing |

- **Retried:** timeouts, connection failures, 5xx and 429. Other 4xx and unusable responses would only fail again.
- **The deadline leaves room for one call to time out on all 3 attempts** (at most about 7.5 s). In that case the caller gets
  502, because HackerRank failed before our deadline passed.
- **The backoff is mainly for rate limiting (429).** The two waits add up to at least 1 second, enough to outlast a limit
  that resets every second. The jitter keeps pages that failed together from retrying at the same moment.
- When the deadline passes, or any call fails for good, the calls still running are cancelled.

## Decisions the assignment left open

- **Text with only whitespace is skipped.** The assignment says to skip null or empty values and does not mention
  whitespace. We treat a blank `about`, `title` or `story_title` as empty, since it carries no information.
- **Text is returned unchanged.** We do not strip or escape HTML, because the right escaping depends on where the
  caller displays it. See the warning above.
- **An unknown author gives `200 []`.** HackerRank also answers 200 with no data, so we cannot tell "unknown" from
  "has no history".
- **Callers do not learn where the data comes from.** Responses and API documentation never mention HackerRank. The
  service interface and its exceptions do not either, so another source, such as our own database, would only need a new
  implementation of `AuthorHistoryService`. The names stay visible in the code behind that interface and in the logs.
- **At most 1,000 pages per author.** If HackerRank reports more, we treat the response as unusable and answer 502.
  Otherwise one wrong page count could use up our memory. The largest real author has 2 pages. Larger
  authors would need a different design, see [Out of scope](#out-of-scope).
- **All or nothing.** If any call fails, the whole request fails. A plain list gives the caller no way to see that
  it is incomplete.

## Trade-offs

- **Parallel fetching.** The user lookup and page 1 run together, and then the remaining pages do. Results are put
  together in page order, whatever order they arrive in. The first failure cancels the calls still running.
  This uses `ExecutorCompletionService`, because `invokeAll` waits for every call to finish even after one has failed.
- **Remaining pages also wait for the user lookup.** Starting them right after page 1 could save a little time when
  the lookup is slower, but would make the code more complex.
- **One pool of 10 for the whole application** (`hackerrank.max-concurrent-calls`). This caps our load on HackerRank,
  but a very large author can delay other requests.
- **The pool barely matters on the real data,** where no author has more than 2 pages. Against a local stub with
  21 pages and 100 ms per call, a request took 0.33 s with 10 threads and 2.34 s with 1.
- **Retries wait on a pool thread.** This keeps the code simple, but while HackerRank is failing, fewer threads are
  free for other requests.
- **`Retry-After` is ignored.** If HackerRank answers 429, we wait for our own backoff
  instead. That outlasts a limit that resets every second, but not one that resets every minute: those requests fail
  with 502.

## Out of scope

- **Circuit breaker.** It would add settings and state to maintain without helping here. We have no fallback data to
  serve, so an open circuit would only turn a 502 into a faster 502. The pool, the timeouts, the 2 retries and the
  overall deadline already limit how much a failing HackerRank can cost us. It would become worth adding with
  steady high traffic, where long outages would keep the shared pool busy with calls that are bound to fail.
- **Authors with more than 1,000 pages.** These should be handled by a background job that notifies the user when it is
  complete.
- **Turning off redirects.** The HTTP client currently follows redirects from HackerRank to any address. HackerRank is a
  third-party API, so we should not let it decide which addresses we call. Redirects should be turned off
  (`spring.http.clients.redirects=dont-follow`).
