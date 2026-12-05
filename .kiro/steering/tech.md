---
inclusion: always
---
# Tech decisions
- Backend: Java 21, Spring Boot 3, Maven wrapper (`./mvnw`) in `backend/`. Records for DTOs. Jackson. JUnit 5 + AssertJ. Keep it simple: blocking `HttpClient`/`RestClient` is fine here (batch job, 8 docs). In NOTES, mention you would use WebClient/virtual threads and a bounded queue at scale (this is your resume strength, show you chose consciously).
- Frontend: React 19, TypeScript strict, Vite, Vitest + React Testing Library. `npx tsc --noEmit` and `npm test` pass offline.
- One Maven module. Pipeline = run mode (argument `pipeline`), API = default mode.
- `interface LanguageModel { ModelResponse complete(ModelRequest) }` with `GeminiLanguageModel`, `RecordingLanguageModel` (decorator), `ReplayLanguageModel`. Provider, model, base URL, requests/minute via config; key from env `LLM_API_KEY` only.
- Never log/persist the key. Send it in a header (`x-goog-api-key`), not in the URL, and never record headers. Test: fixtures contain no key-like strings.
- No magic strings: statuses, confidence levels, field types, flag codes are enums/constants. Field ids are data, never code.
- No silent fallbacks: invalid/failed -> `unknown` WITH a note, or fail loudly. Never swallow exceptions.
- Rate limits: bounded retries, exponential backoff + jitter, honour `Retry-After`, simple throttle from config, skip docs with existing output unless `--force`.
- Commit small and often (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Reviewers read the history.
- The interview culture values terminal fluency: everything must build and run from the CLI (`./mvnw test`, `./mvnw spring-boot:run`, `npm run dev`). Don't depend on IDE-only run configs.
