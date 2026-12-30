# Contributing

## The best contribution is a PDF

One that jexter gets wrong. [Open an issue](https://github.com/Bloechle/sugarcube-jexter/issues/new/choose) with the file, or the smallest one that
shows the same fault, and say what you expected. Issues are public: never attach a document that is not yours to publish.

## Before you write code

Open an issue first for anything beyond an obvious fix. A few rules hold the engine together, and a change that breaks one cannot be merged,
however good it is.

- **The page never changes.** Analysis adds structure by reference. It paints nothing.
- **One authority per concern.** One class owns lines, one owns spaces, one owns reading order. If two places decide the same thing, one is
  wrong.
- **Geometry, not words.** The analysis has no word list and no pattern on content.
- **The format has versions.** A change to the pages of an OCD-EPUB is a new version, [designed first](doc/FORMAT.md#versions).
- **Measured, not claimed.** Say what you measured, before and after.

[AGENTS.md](AGENTS.md) holds the full map of the code and its rules, for people and for coding agents alike.

## Build and test

You need a JDK 25 or newer and Node. The libraries are in `lib/`.

```bash
node nimbus-jexter.cjs --run=jar "$PWD"     # _artifacts/sugarcube-jexter.jar
node nimbus-jexter.cjs --run=test           # what CI runs: a few minutes, must end on « ALL GATES GREEN »
```

`mvn -q package` works for an IDE. Warnings are errors. A fault you fix gets a page in `test/Fixtures.java` that shows it and a check in
`test/Gates.java` that was red before.

## Pull requests

- One subject each. A refactoring and a fix are two pull requests.
- Code, comments and documentation in English. A document that your change makes wrong is part of the change.
- Every commit is signed off (`git commit -s`), under the [Developer Certificate of Origin](https://developercertificate.org/).

jexter is published under the [PolyForm Noncommercial License](LICENSE.md) and under a [commercial licence](COMMERCIAL.md). That is possible only if one entity may license all of it. Your first pull
request therefore includes this sentence:

> I grant Sugarcube Information Technology Sàrl a perpetual, worldwide, non-exclusive, royalty-free licence to use, modify, sublicense
> and relicense my contribution, including under commercial terms, and I confirm I have the right to grant it.

You keep the copyright of what you wrote. Without this sentence the contribution cannot be accepted.

## Security

A vulnerability is reported [in private](SECURITY.md). Everyone here follows the [code of conduct](CODE_OF_CONDUCT.md).
