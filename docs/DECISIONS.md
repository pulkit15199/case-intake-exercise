# Decisions log (feeds NOTES.md and your interview answers)
Format: Date | Decision | Alternatives | Why | Trade-off

1. Quotes from model, positions computed in code | trust model offsets | LLMs miscount characters; provenance is 15 points | need a tolerant matcher (case/whitespace)
2. Fixtures keyed by docId + purpose, not prompt hash | hash of prompt | replay must survive catalog change | less strict matching
3. CatalogLoader is a plain class, not a Spring @Component | inject CatalogLoader as a bean | plain class is testable with `new CatalogLoader(new ObjectMapper())` without a Spring context | callers must wire it manually; CatalogConfig does this in one line
4. CatalogConfig creates its own ObjectMapper | inject Spring's auto-configured ObjectMapper | catalog loading needs only basic JSON; avoids depending on JacksonAutoConfiguration being present (Spring Boot 4 does not auto-configure ObjectMapper with just spring-boot-starter-webmvc) | a second ObjectMapper instance exists at runtime, but its configuration is irrelevant for catalog deserialization
5. Spring Boot 3.5.16 (not 4.x) | Spring Boot 4.0.0 was what Spring Initializr offered on this date | the brief specifies Spring Boot 3; Boot 3 uses the standard spring-boot-starter-web and spring-boot-starter-test names; Boot 4 renamed them to webmvc/webmvc-test and dropped JacksonAutoConfiguration from the web starter | Boot 3.x maintenance releases are still published; 3.5.16 is the latest 3.5.x as of this date
