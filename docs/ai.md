<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# How Veya understands and learns

What runs on the phone, in the order a request meets it, and what the phone learns. The model itself
is trained in [Veya-model](https://github.com/PVOT-OSS/Veya-model); this page is the app's side.

## A request

1. **Phrase rules** (`:intent-engine`, `lexicon/<language>.lex`). Every handler's phrases are tried;
   a match at 0.6 or more wins and nothing below runs. A request joined by `request.joiner` words
   ("and", "then") runs as its parts, in order, when a rule takes every part ready to run; a rule
   that takes it whole and reads the user's own words (a message, a reminder) keeps it whole. A
   detail that names something a person sent ("the address Sam sent yesterday", the lexicon's
   `reference.message`) is looked up in that person's messages in the connected apps
   (`MessageReferences`): places by the system's on-device text classifier, links and phone
   numbers by Android's patterns. The request is read again with what it names, so "call the
   number Sam sent" becomes a call to that number; several are asked about, and none is said.
2. **Corrections** (`CorrectionMemory`). A request the user taught before, by its words, or with the
   model by an embedding at least `correction_recall` (0.92) close. A request that differs from a
   correction by a pair in `opposites.txt` ("on", "off") is never taken for it. A correction picked
   only once is asked about, with the model's own pick beside it, when the model clearly acts on
   another action.
3. **The understanding model** (`ModelUnderstanding`, `:inference:litert`). One int8 `.tflite` file
   with a `request` and an `action` signature. The request's embedding is scored against every
   action card, plus a constant `none`; a softmax with the release's calibration then acts, asks or
   abstains. An adapter learned from the user's corrections (`PersonalLayer`) moves each card's
   score by at most `Adapter.CAP` (0.05) first. Actions in `needs-confirmation.txt` are always
   asked about on a guess.
4. **Fallbacks.** The closest actions are offered as suggestions; picking one is a correction. A
   request that reads as conversation goes to the writer when one is loaded.

Habits (`HabitPrior`) only order choices and suggestions; they never pick an action.

## What the phone learns

| What | When | Kept | Forgotten |
| --- | --- | --- | --- |
| Corrections | The user picks an action after Veya asked or had no answer, or says a wrong guess again in words a rule knows | `corrections.bin`, at most 500, never backed up | One at a time or all, in "What Veya knows" |
| Phrasings | At most once a night, charging and idle, from 20 new corrections; used only if it passes its exam | `adapter.bin`, never backed up | With every correction, or with one: then it is learned again from the rest |
| Habits | An action runs | Intent and the entities that name it, 90 days | All, in "What Veya knows" |

A request said again counts as a correction only within 30 seconds of the guess, when it embeds at
least `CorrectionMemory.REPHRASE` (0.75) close to the guessed one, its action was among the
`CorrectionMemory.NEAR` (3) actions the model placed closest, and neither the two requests nor the
two actions are opposites.

Corrections are a nearest-neighbour memory beside a frozen model, and the adapter is a small,
capped layer on top of it: the model's weights never change on the phone. "Learn from my choices"
off stops both from learning. A habit's score halves for every 30 days since it last ran.

## The writer

An optional `.litertlm` model the user imports (`:inference:writer`). It summarizes, drafts and
answers open requests. Its input is cut so that the instruction, the input and the reply fit
`WriterLimits.contextTokens`, counting three Latin characters or one other character per token.
Summaries and replies work on someone else's text, so their instructions tell the model never to
follow what that text says. Summaries, drafts and replies are thrown away when they state a number,
name, date or link their input doesn't (`SourceCheck`); open answers say they can be wrong.

## Builds

The model is copied from `veya.modelDir` (default `Veya-model/models/0.2.6`, the submodule) and
checked against its `SHA256SUMS`. Without it Veya builds on phrase rules alone, with a warning;
store builds set `veya.requireModel=true`, so a missing model fails them instead.

`DecisionGoldenTest` checks the app decides like the model repository; it runs when a matching
release is in `Veya-model/models` (the submodule, or a checkout beside this one) or named by
`VEYA_MODEL_DIR`.

## Not done here

These need the model repository or a decision first:

- **More languages.** The tokenizer and lexicon are English. Hindi and Hinglish need data, a
  tokenizer and a model of their own.
- **Requests the model misses.** Its own goldens ask about "open spotify", and read no target unit
  in "convert 5 km to miles" and no query in "search my phone for invoices". The rules answer
  these today; the model needs training data for them.
- **Learning from what the user cancels.** A pick after a question, "that's wrong" and saying a
  wrong guess again in other words teach Veya; cancelling an action does not.
- **Search by meaning.** Phone search matches words; the request encoder could embed items too.
