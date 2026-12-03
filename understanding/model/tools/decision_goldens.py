# SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Writes the decision golden file for :understanding:model with the model repository's own code.

    ~/apps/Veya-model/.venv/bin/python understanding/model/tools/decision_goldens.py \
        --model ~/apps/Veya-model --export ~/apps/Veya-model/exports/proto

Runs the export's int8 request encoder on LiteRT for each text and writes decision-goldens.jsonl: first the
SHA-256 of the release files the goldens hold for, then one line per text with the token ids, the request
embedding (rounded, and decided on as rounded), the slot tag of every token in use, and what
`veya_model.calibration.decide` and `veya_model.pairs.spans` make of them with the export's labels.json and
actions.json. Only the picked action's slots are kept, as Veya keeps them. Texts whose best probability lies
within a hair of the abstain threshold are left out, so float and double arithmetic agree.
"""

import argparse
import hashlib
import json
import sys
from pathlib import Path

import numpy as np

RESOURCES = Path(__file__).resolve().parent.parent / "src/test/resources/org/prauga/assistant/understanding/model"
PINNED = ("tokenizer.json", "labels.json", "actions.json")
DIGITS = 6
HAIR = 1e-3

# Already normalised as Veya's Utterance does it (lowercase, no edge punctuation, no fillers), so that both
# sides read the same string.
TEXTS = [
    "set a timer for 10 minutes",
    "pls timer 10 min",
    "timer 5 min",
    "wake me up at 7 am",
    "battery",
    "juice left on my phone",
    "how much charge is left",
    "flashlight please on",
    "turn off the torch",
    "open spotify",
    "launch the camera app",
    "open wifi settings",
    "what time is it",
    "whats the date today",
    "convert 5 km to miles",
    "what is 18 percent of 240",
    "call 555 0100",
    "text mom i'm running late",
    "send a message to sam saying see you soon",
    "email alex about the meeting",
    "search my phone for invoices",
    "summarise this text the cat sat on the mat",
    "navigate to the airport",
    "play some jazz",
    "take a photo",
    "hello",
    "thanks a lot",
    "who are you",
    "goodbye",
    "why is the sky blue",
    "write me a poem about the sea",
    "what's the capital of peru",
    "asdf qwer zxcv",
    "how many days until christmas",
    "what's on my calendar tomorrow",
]


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", type=Path, required=True, help="the Veya-model checkout")
    parser.add_argument("--export", type=Path, required=True, help="an export with its tflite and json files")
    args = parser.parse_args()
    sys.path.insert(0, str(args.model))
    from ai_edge_litert.interpreter import Interpreter
    from tokenizers import Tokenizer

    from veya_model import calibration, encoder, pairs

    tok = Tokenizer.from_file(str(args.export / "tokenizer.json"))
    labels = json.loads((args.export / "labels.json").read_text(encoding="utf-8"))
    cards = json.loads((args.export / "actions.json").read_text(encoding="utf-8"))
    tags = labels["tags"]
    cal = labels["calibration"]
    actions = [c["action"] for c in cards]
    slots = {c["action"]: {s["name"] for s in c["slots"]} for c in cards}
    matrix = np.array([c["embedding"] for c in cards], dtype=np.float32).astype(np.float64)
    request = next(
        line.split()[1].lstrip("*")
        for line in (args.export / "SHA256SUMS").read_text().splitlines()
        if line.split()[1].lstrip("*").startswith("veya-request-")
    )
    interpreter = Interpreter(model_path=str(args.export / request))
    interpreter.allocate_tensors()
    inputs = {d["name"]: d["index"] for d in interpreter.get_input_details()}
    outputs = {d["name"]: d["index"] for d in interpreter.get_output_details()}

    def tensor(names: dict, part: str) -> int:
        return next(index for name, index in names.items() if part in name)

    lines = [json.dumps({"release": {name: sha256(args.export / name) for name in PINNED}})]
    kept = 0
    for text in TEXTS:
        ids, mask, offsets = encoder.encode(tok, [text], encoder.REQUEST_LENGTH, pad_to_length=True)
        interpreter.set_tensor(tensor(inputs, "input_ids"), ids.numpy().astype(np.int32))
        interpreter.set_tensor(tensor(inputs, "attention_mask"), mask.numpy().astype(np.int32))
        interpreter.invoke()
        raw = interpreter.get_tensor(tensor(outputs, "embedding"))[0]
        logits = interpreter.get_tensor(tensor(outputs, "slot_logits"))[0]
        embedding = [float(np.float32(round(float(v), DIGITS))) for v in raw]
        probs = calibration.softmax((matrix @ np.array(embedding)).tolist(), cal["temperature"])
        if abs(max(probs) - cal["abstain_threshold"]) < HAIR:
            continue
        decision = calibration.decide(probs, actions, cal["abstain_threshold"], cal["clarify_margin"])
        size = int(mask[0].sum())
        token_tags = [int(t) for t in logits.argmax(-1)[:size]]
        found = pairs.spans([tags[t] for t in token_tags], offsets[0][:size], text)
        picked = [decision.action] if decision.action else list(decision.choices)
        row = {
            "text": text,
            "ids": ids[0, :size].tolist(),
            "embedding": [round(v, DIGITS) for v in embedding],
            "tags": token_tags,
            "outcome": decision.outcome,
            "actions": picked,
            "slots": [{k: v for k, v in found.items() if k in slots[a]} for a in picked],
        }
        lines.append(json.dumps(row, ensure_ascii=True))
        kept += 1
    (RESOURCES / "decision-goldens.jsonl").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{kept} of {len(TEXTS)} texts")


if __name__ == "__main__":
    main()
