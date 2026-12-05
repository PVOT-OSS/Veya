# SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Writes the tokenizer golden files for :understanding:model with the model repository's own code.

    ~/apps/Veya-model/.venv/bin/python understanding/model/tools/tokenizer_goldens.py \
        --model ~/apps/Veya-model --export ~/apps/Veya-model/exports/phase-2.1

Copies the export's tokenizer.json and writes tokenizer-goldens.jsonl beside it: one line per text with
the ids, attention mask length and offsets that `veya_model.encoder.encode` gives (offsets converted from
code points to UTF-16, as Kotlin strings count).
"""

import argparse
import json
import sys
from pathlib import Path

RESOURCES = Path(__file__).resolve().parent.parent / "src/test/resources/org/prauga/assistant/understanding/model"

EDGE_CASES = [
    "",
    " ",
    "set a timer for 10 minutes",
    "Set a Timer for 10 MINUTES!",
    "what's the time?",
    "it's 5 o'clock, isn't it",
    "call 555-0100 now",
    "email sam@example.com about lunch",
    "remind me at 7:30pm",
    "convert 3.5 kg to lbs",
    "50% of 200",
    "(2 + 3) * 4 = ?",
    "price is $12.99 or €11",
    "naïve café résumé",
    "ÀÉÎÕÜ àéîõü",
    "İstanbul",
    "ǅungla",
    "straße STRASSE",
    "Ωμέγα ΣΊΣΥΦΟΣ",
    "Привет, мир",
    "مرحبا بالعالم",
    "नमस्ते दुनिया",
    "日本語のテキスト",
    "中文测试一下",
    "한국어 텍스트",
    "emoji 😀 and 👍🏽 here",
    "family 👨‍👩‍👧 emoji",
    "zero​width space",
    "soft­hyphen",
    "tab\tand\nnewline\r\nend",
    "non breaking em　ideographic",
    "vertical\u000btab\u000cform\u0085next",
    "unit\u001fseparator",
    "nul\u0000char and � replacement",
    "private  use",
    "curly ’quotes’ and “double”",
    "dashes – and — and ‐",
    "ellipsis… and ¿qué? ¡sí!",
    "«guillemets» and 「brackets」",
    "under_score and hash#tag and back`tick",
    "pipes | and ~tilde^ and <angle>",
    "[CLS] already here [SEP]",
    "x[UNK]y and [PAD]",
    "[cls] lower case is not special",
    "supercalifragilisticexpialidocious",
    "a" * 100,
    "b" * 101 + " short",
    "antidisestablishmentarianism pneumonoultramicroscopicsilicovolcanoconiosis",
    "𝔘𝔫𝔦𝔠𝔬𝔡𝔢 math letters",
    "𐐀𐐁 deseret capitals",
    "𠀀𠀁 supplementary ideographs",
    "123456789012345678901234567890",
    "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen "
    "seventeen eighteen nineteen twenty twenty-one twenty-two twenty-three twenty-four twenty-five "
    "twenty-six twenty-seven twenty-eight twenty-nine thirty thirty-one",
    "   leading and trailing   ",
    "hey veya, can you please turn on the torch",
    "pls timer 10 min",
    "wats the battery",
    "text mom i'm running late",
    "open settings > wi-fi",
]


def utf16(text: str, index: int) -> int:
    return len(text[:index].encode("utf-16-le")) // 2


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", type=Path, required=True, help="the Veya-model checkout")
    parser.add_argument("--export", type=Path, required=True, help="an export with tokenizer.json, actions.json")
    args = parser.parse_args()
    sys.path.insert(0, str(args.model))
    from tokenizers import Tokenizer

    from veya_model import encoder

    tok = Tokenizer.from_file(str(args.export / "tokenizer.json"))
    cards = json.loads((args.export / "actions.json").read_text(encoding="utf-8"))
    texts = [(t, encoder.REQUEST_LENGTH) for t in EDGE_CASES]
    for card in cards:
        texts += [(e, encoder.REQUEST_LENGTH) for e in card["examples"]]
        texts.append((card["text"], encoder.CARD_LENGTH))

    RESOURCES.mkdir(parents=True, exist_ok=True)
    # The repository's end-of-file hook wants a final line feed; JSON readers ignore it.
    copied = (args.export / "tokenizer.json").read_text(encoding="utf-8")
    (RESOURCES / "tokenizer.json").write_text(copied if copied.endswith("\n") else copied + "\n", encoding="utf-8")
    with (RESOURCES / "tokenizer-goldens.jsonl").open("w", encoding="utf-8") as out:
        for text, length in texts:
            ids, mask, offsets = encoder.encode(tok, [text], length, pad_to_length=True)
            size = int(mask[0].sum())
            row = {
                "text": text,
                "length": length,
                "ids": ids[0, :size].tolist(),
                "starts": [utf16(text, a) for a, _ in offsets[0][:size]],
                "ends": [utf16(text, b) for _, b in offsets[0][:size]],
            }
            out.write(json.dumps(row, ensure_ascii=True) + "\n")
    print(f"{len(texts)} texts")


if __name__ == "__main__":
    main()
