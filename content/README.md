# Your syllabus and questions

Put your own files in this folder. The GitHub build packs them into the APK, so the next APK you
download contains them. You can also import one file from inside the app (My Content).

## File names

The build only loads files with these endings. Files starting with `_` and this README are ignored.

| Ending | Contents |
|---|---|
| `.syllabus.csv` or `.syllabus.json` | exams, subjects and topics |
| `.questions.csv` or `.questions.json` | multiple-choice questions |

Syllabus files load first, then question files. A question must point to a topic that exists.
Copy `_template.syllabus.csv` and `_template.questions.csv` and rename them, for example
`my-sql.syllabus.csv`.

## Syllabus columns

`exam_code, exam_name, subject, subject_importance, topic, estimated_minutes, difficulty, prerequisites`

- `exam_code`: 2 to 20 capital letters, digits or underscores (for example `UPSC`, `SQL`).
- `subject_importance` 1 to 5, `difficulty` 1 to 5, `estimated_minutes` 5 to 600.
- `prerequisites`: topic names separated by `;`. A cycle makes the whole exam fail to load.

## Question columns

`id, exam_code, subject, topic, prompt, option_a ... option_d, answer, explanation, source, license, verification, version, origin`

- `answer` is the letter of the correct option (A to E).
- `subject` and `topic` must match the syllabus exactly.
- Keep the same `id` to update a question. Its version goes up when the text changes, and past quiz
  attempts keep the old text.
- A question counts toward **official scores** only when `verification` is `VERIFIED` **and** both
  `source` and `license` are filled in. Anything else is treated as unverified practice.
- `origin` is `USER` for your own questions. Rows marked `SAMPLE` or `AI` are never treated as verified.

## JSON

A JSON file is either an array of objects with the same keys as the CSV columns, or an object with a
`rows` array. Options may also be written as `"options": ["a", "b", "c", "d"]`.

## Rules

Only plain text. Links using `javascript:`, `file:`, `content:` or `intent:` are rejected.
Do not add questions you do not have the right to use.
