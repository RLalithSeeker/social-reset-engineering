# The sorter on the phone

When the AI is off or out of reach, the phone itself decides whether a reason is a need, an urge,
a break or too vague to tell. `ReasonSorter.kt` does that with a table of 130 KB made here. It
reads English and Hindi written in Latin letters. Danger words are not left to it: fixed rules in
`LocalKeeper.kt` look for them first.

| File | Contents |
|---|---|
| `sentences.jsonl` | Training sentences, written by open models |
| `check.tsv` | 80 sentences written by hand, never trained on: half to tune with, half for the final number |
| `generate.py` | Writes more sentences (needs `GROQ_API_KEY`) |
| `train.py` | Trains, reports, and writes `reasons.bin` and the file that keeps both sides equal |

```
pip install -r training/requirements.txt
python training/train.py
```

## Results

On the 40 sentences of the final half, December 2026. It was looked at twice, before and after a last
addition of training sentences, with the same result:

| Sorter | Right | Hinglish | Size |
|---|---|---|---|
| This one | 35 of 40 | 14 of 14 | 130 KB |
| Qwen3.5 2B, 4 bit, asked with examples | 28 of 40 | 9 of 14 | 1.3 GB |
| Word list used before | 10 of 40 | - | - |

Neither an urge read as a need or a break, nor a need read as an urge, was among its mistakes.
Forty sentences are few, and the same person wrote them and the app: expect a real rate somewhere
between 75 and 95 percent. Smaller or differently built models did worse on the tuning half:
LFM3 1.7B 26 of 40, Qwen3.5 0.8B 19, Needle 3 and Gemma 4 E2B (2 bit) 14, Gemma 3 270M 13,
LFM2.5 350M 9. The tuning half is no measure of this sorter any more: some training sentences
were added after looking at it.
