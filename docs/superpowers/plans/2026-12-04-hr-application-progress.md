# HR Application Progress Implementation Plan

> Execute inline using superpowers:executing-plans.

**Goal:** Show the approved read-only recruitment progress above HR profile tabs.
**Architecture:** Reuse ApplicationProgress with optional title/surface props and shared progress CSS. Preserve candidate behavior and existing status/history logic.
**Tech Stack:** React, TypeScript, CSS, Next.js.
**Spec:** ../specs/2026-12-04-hr-application-progress-design.md

## Constraints and review focus

No API changes, dependencies or step interactions. Preserve terminal states, completion, candidate styling and mobile vertical layout. The progress remains visible across tabs and follows successful workflow updates.

## Task: Integrate the shared progress card

- [x] Extract progress CSS from candidate-journey.css into application-progress.css, imported by ApplicationProgress; retain current selectors and responsive behavior.
- [x] Add optional title and className props; default to candidate copy/surface. Give the heading and description explicit shared typography.
- [x] Render ApplicationProgress in HrApplicationDetailView after its header with title “Tiến trình tuyển dụng”, className “hr-surface”, application.status and application.history.
- [x] Run typecheck and focused ESLint; run existing HR workspace and candidate journey browser checks, including responsive screenshots. Review diff for unintended changes.

## Verification

`npm run type-check`, focused ESLint and `git diff --check` passed. Existing HR workspace/candidate journey suite: 24 passed, 6 opt-in screenshot cases skipped. Additional browser verification with fixture data passed for all seven statuses, read-only controls, persistence across tabs, desktop/tablet horizontal layout, mobile vertical layout and no horizontal overflow. Screenshots: docs/design/hr-application-progress/. No API or dependency changes.
