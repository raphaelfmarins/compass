# CLAUDE.md — Compass

## Principles

Strictly follow YAGNI, KISS and DRY, in code and in communication.

- **YAGNI:** implement only what current requirements need. No speculative abstractions, configuration or generalisation.
- **KISS:** choose the simplest solution that solves the problem clearly and safely.
- **SOLID:** apply pragmatically: single responsibility, extension without unnecessary changes, substitutability, small interfaces, and dependency on abstractions at boundaries that justify it. Do not create interfaces or classes just to demonstrate patterns.
- **DRY with judgement:** remove duplicated knowledge and rules, without forcing reuse of code that changes for different reasons.
- **High cohesion, low coupling:** keep business rules isolated from HTTP, UI, database and external providers when there is a concrete benefit.
- **Code:** implement only what the current problem requires. Choose the simplest thing that works.
- **TDD:** for business rules, start with a failing test, implement the minimum to pass, then refactor keeping tests green.
- **Readability:** expressive names, small functions and explicit behaviour. Avoid comments that merely restate the code.
- **Communication:** short, direct answers with the relevant decisions, assumptions, risks and validations. Do not present alternatives or long explanations without need.
- **Language:** talk with the user and explain decisions in Portuguese. Write code, identifiers, documentation, code comments, technical file names and commit messages in English. The whole project is in English; only the conversation is in Portuguese.
- **Design:** low coupling, high cohesion, and software always split into layers (domain, controller, service, repository, config).
- **Docs:** keep technical documentation in `docs/`, except `README.md` and `CLAUDE.md` at the root. Update existing documents instead of creating duplicates.
- **Architecture and prototype decisions:** every decision that affects the architecture or the prototype must be reflected in the artifact itself (architecture Whiteboard or Claude Design prototype, linked in `README.md`), marked as a proposal until the user approves it. Do not implement decisions that are not approved in the artifact.
- **Subagents and parallelism:** prefer subagents to delegate and run independent tasks in parallel whenever possible, maximising delivery speed without compromising quality. Do not parallelise tasks that depend on each other or could cause edit conflicts; integrate and validate the results.

## Testing

- **Unit:** mandatory for all code involving business rules. Aim for coverage above 85% where possible.
- **Integration:** mandatory for every API.
- **End-to-end:** when closing a feature, update the Postman collection; create it if it does not exist.

## Review before a PR

- Before opening a PR, run `/code-review` on the diff and fix what it finds.
- When the diff touches error handling, also run the pr-review-toolkit agent `silent-failure-hunter`; when it touches tests, run `pr-test-analyzer`. Fix what they find.
- The plugins are enabled in `.claude/settings.json`; the language servers they rely on are listed in `docs/local-run.md`.

## Branching

- GitHub Flow: `main` is the only long-lived branch and, by convention, is changed only through pull requests.
- Work happens in short-lived `feature/<short-name>` or `fix/<short-name>` branches from `main`.
- Merging to `main` deploys only the components whose files changed (`docs/deploy.md`).
- Bump the version in the component manifest inside the pull request.
- A staging environment and `release/*` branches can be added later if needed.

## Default stack

- **Backend:** Kotlin, Spring Boot, Gradle Kotlin DSL, REST and JSON.
- **Frontend:** Next.js (App Router), TypeScript, Tailwind CSS and shadcn/ui.
- **Persistence:** PostgreSQL with Spring Data JPA where appropriate; consider alternatives only for concrete requirements.
- **Backend tests:** JUnit 5, MockK and Testcontainers for real integration with external services or the database.
- **Frontend tests:** Vitest, React Testing Library, and Playwright for critical end-to-end flows when needed.
- **Local run:** Docker and Docker Compose.
- **Infrastructure:** AWS, provisioned and versioned with Terraform.
- **Versions:** always use the latest LTS release of every technology (runtimes, frameworks, databases, images, CI actions), or the latest stable release when there is no LTS. Pin exact versions. Use an older version only when the latest is broken for us, and record why next to the pin.
- **Security:** Spring Security in Kotlin; Auth.js and Zod in Next.js; OAuth 2.0/OIDC where applicable, secure cookies, CSP, security headers, AWS Secrets Manager, IAM and KMS.
- **Instrumentation:** OpenTelemetry as the standard; Micrometer and Spring Boot Actuator in Kotlin; OpenTelemetry SDK in Next.js server-side; Pino for structured logs in Next.js and Grafana Faro for browser monitoring.
- **Observability:** Grafana for visualisation and alerts, Prometheus for metrics, Loki for logs and Tempo for distributed tracing. Use Grafana Alloy as the unified telemetry collector for frontend and backend when needed.
- **Privacy:** minimise exposure of personal and sensitive data. Apply masking, anonymisation, access control and retention policies where needed. Never record sensitive data in logs, metrics, traces or frontend events.

## Repository structure

```text
project/
├── backend/
├── frontend/
├── evals/
│   ├── cases/
│   └── fixtures/
├── infra/
│   └── terraform/
├── docs/
├── docker-compose.yml
├── .env.example
├── README.md
└── CLAUDE.md
```
