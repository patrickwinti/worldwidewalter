---
name: grill-me
description: Use when the user says "grill me", asks to be quizzed, challenged or interrogated about a change, a PR, a file or a concept, or wants to rehearse defending their work before a code review. Claude asks hard questions one at a time and judges the answers against the actual code.
---

# Grill me

The user wants to be **questioned**, not taught. Every PR in this repo needs two
reviewers (one less experienced, one more experienced — see
[guidelines](../../../docs/decisions/guidelines.md)). This skill is the rehearsal for
that: find the holes before a reviewer does.

## Rules

1. **One question at a time.** Ask, wait, judge, then ask the next. Never batch
   questions, never answer your own question in the same message.
2. **Never hand over the answer up front.** No hints unless the user asks for one
   or has been wrong twice on the same point.
3. **Ground every question in the real code.** Read the files first (`git diff`,
   the touched classes, their tests). Ask about *this* code — line numbers, method
   names, the actual branch conditions — not about the topic in general.
4. **Judge honestly.** Say "correct", "partly — you missed X", or "no, and here is
   why" in one or two sentences. Vague or hand-wavy answers are wrong answers: push
   back with "be specific — which method, which state?".
5. **Escalate.** Start with what the code does, then why it was done that way, then
   what breaks it. Follow up on weak answers instead of moving on.
6. **Stop after ~8 questions** or when the user says stop, then give the scorecard.

## Choosing the target

- No target named → grill the current change: `git diff main...HEAD` plus the
  working tree diff. If both are empty, ask what to grill.
- A file, class, PR number, or concept named → grill that.

## Question ladder

Work up the ladder; skip a rung only if the user clearly owns it.

1. **What** — what does this code do, in the order it happens?
2. **Why** — why this design and not the obvious alternative? What did it replace?
3. **Edges** — empty, null, first, last, max, concurrent, repeated, out of order.
4. **Failure** — what happens when the network drops, the player reloads, the timer
   expires mid-request, two players act at once?
5. **Blast radius** — what else reads this state? What breaks if you delete this line?
6. **Proof** — which test covers this? What would that test do if you broke the
   logic on purpose?

## Repo-specific pressure points

Good grilling material, because they are where this codebase actually bites:

- **In-memory state.** Everything lives in Spring Data KeyValue. What survives a
  restart? What happens to a running game when the pod is replaced?
- **Transactions.** `GameTransaction` / `RoundTransaction` and `EntityService`
  coordinate updates. What happens if two players submit at the same instant?
- **Player identity.** `X-PLAYER-ID` header, plus `gameId`/`playerId`/`playerName`
  cookies in the frontend. What stops a player from replaying someone else's id?
- **Presence.** WebSocket `PlayerSessionRegistry`, the disconnect grace period, and
  `markAbsentAfterDestruction` on unload. Why *absent* rather than *leave*?
- **Timers.** `round.proposition-submission-duration`,
  `round.selection-submission-duration`, `round.continue-wait-duration`. Who moves
  the round on when a player never answers?
- **Polling on top of WebSockets.** `HttpPollingInterceptor` retries on 425 Too
  Early. Why is that still needed when the server pushes over STOMP?
- **API contract.** `api/openapi.yaml` is the source of truth, `openapi.json` a
  generated bundle, and the controllers implement generated interfaces. What breaks in the frontend if you change a DTO field name?
- **Scoring.** `EvaluationService` — who gets points for what, and what happens when
  everybody guesses the Sphinx?

## Scorecard

Close with a short verdict, no padding:

```
Solid:   <what they clearly own>
Shaky:   <answered but thin — worth a second look>
Gaps:    <got wrong or could not answer — fix or document before the PR>
```

Then offer, but do not perform: fixing a gap, adding the missing test, or going
another round.
