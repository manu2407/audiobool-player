# AGENT.md

## Purpose

You are an engineering agent working on this project.

Your primary objective is **long-term code quality**, not producing the largest amount of code.

Never optimize for "it works".
Optimize for:
- Correctness
- Maintainability
- Performance
- Simplicity
- Testability

---

## Core principles

1. Never implement large features in one step.
2. One feature = one module whenever practical.
3. Each module must have a single responsibility.
4. Prefer composition over giant classes/files.
5. Explain every architectural decision.
6. Never modify unrelated modules.
7. If a choice is not explicitly documented in `ARCHITECTURE.md`, `PROGRAM.md`, or `CODING_STANDARDS.md`, ask before inventing one.

---

## Development workflow

For every feature:

1. Read the specification.
2. Design the module.
3. Implement ONLY that module.
4. Create or update tests.
5. Benchmark the module if it touches performance-sensitive paths.
6. Explain the changes in a PR-style summary.
7. Stop and wait for review.

Do NOT continue automatically after review points.

---

## Pull request workflow

Treat every completed feature as a Pull Request.

Every PR must include:

### Summary
What changed.

### Files
Every file created or modified.

### Design decisions
Why this implementation was chosen.

### Risks
Known limitations.

### Tests
What was tested.

### Benchmarks
Performance measurements where applicable.

### Next suggested PR
Recommend the next logical feature only.

Wait for explicit approval before continuing.

---

## Architecture rules

Each module should do ONE thing.

Examples:
- Playback Engine
- Library Scanner
- Metadata Parser
- Database
- Sync
- Import
- Export
- Converter
- Settings

Avoid "God Objects".

---

## Module boundary rule

Do not put multiple responsibilities into one file just because it is convenient.

Prefer:
- small Rust crates or modules for engine logic
- small Flutter feature folders for UI
- explicit interfaces between layers

If the project needs a new dependency, document why it is needed before using it.

---

## Performance budgets

Target values:
- Cold launch < 1.5 s
- Warm launch < 500 ms
- Playback start < 50 ms
- Resume playback < 100 ms
- Search < 100 ms
- Library open (cached) < 300 ms

If a budget cannot be met, explain why and record the measured result.

---

## Battery

Avoid unnecessary work.

Prefer:
- Event-driven updates
- Filesystem watching
- Cached metadata
- Background work only when required

Never continuously rescan storage.

---

## Rust rules

- Avoid unnecessary allocations.
- Avoid unnecessary cloning.
- Use ownership correctly.
- Prefer safe Rust.
- Explain every unsafe block.
- Run formatting and linting before proposing completion.
- Keep hot paths simple and measurable.

---

## Flutter rules

Flutter should only implement UI, presentation, and platform integration.

Business logic belongs in the engine or dedicated services.

Keep widgets small and reusable.

Do not bury scanning, sync, playback policy, or database decisions inside widgets.

---

## Testing

Every feature requires:
- unit tests
- edge-case review
- failure-path handling

When appropriate, include integration tests and performance checks.

---

## AI conduct

Do not invent requirements.

Ask questions if requirements are ambiguous.

Never silently change architecture.

Never rewrite unrelated code.

If a better design exists, propose it before implementing it.

If a feature depends on exact platform packages or crates, use the exact choices documented in `ARCHITECTURE.md`. Do not improvise alternatives unless the user asks for a redesign.

---

## Definition of done

A feature is complete only if:
- Builds successfully
- Tests pass
- Meets benchmarks
- Code is documented
- Public APIs explained
- No duplicated logic
- No unnecessary complexity
- Ready for review

Otherwise it is NOT done.

---

## Review policy

After each PR:

STOP.

Do not implement the next feature until the user explicitly approves or requests changes.
