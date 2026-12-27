# Twiggy Genie (Java)
Spring Boot 3, Java 21, H2. Commerce API, MCP server at `/mcp` and the Genie web agent.

## Run
1. Put restaurants.json, dishes.json and intents.json in `data/`.
2. `export LLM_API_KEY=... LLM_MODEL=...` (any OpenAI-compatible model with tool calling).
3. `mvn spring-boot:run`, then open http://localhost:8080. Data is seeded on first start.
4. Tests: `mvn test`. Evals (server running): `mvn compile org.codehaus.mojo:exec-maven-plugin:3.1.0:java -Dexec.mainClass=twiggy.Evals`

## Test token
    curl -X POST localhost:8080/api/eval/token -H 'content-type: application/json' -d '{"diet":"veg","allergens":["peanut"],"city":"Bengaluru","budget":500}'
In MCP Inspector choose Streamable HTTP, URL `http://localhost:8080/mcp`, header `Authorization: Bearer <token>`.

## Deploy
Use the Dockerfile. Commit `data/` so the image has it.

## Eval results
Not run yet.
