# Security

jexter opens files that anyone may have written. A PDF is an attacker's file format, and reading one safely is part of the job.

## Reporting a vulnerability

**Please do not open a public issue.** Use
[private vulnerability reporting](https://github.com/Bloechle/sugarcube-jexter/security/advisories/new), or write to
**contact [at] sugarcube.ch** with `jexter security` in the subject.

Say which version or commit, what an attacker gains, and attach the smallest file that shows it. You will hear back within a few working
days. This is a small project, without a bounty. You are credited in the advisory unless you prefer otherwise.

## In scope

- A file that makes the engine read or write outside its output, run a command or reach the network.
- A small file that takes unbounded memory or time.
- A generated document that carries a script, or a link other than `http`, `https` and `mailto`.
- A redaction reported as clean that leaves something recoverable under its zones.
- A web page that reaches one of the local applications.

Vulnerabilities of Apache PDFBox itself go to [its project](https://pdfbox.apache.org/). Attacks that need control of the machine are out of
scope.

## What the engine guarantees

| | |
|---|---|
| **Memory** | Every member of a container, picture, canvas and page selection has a limit, checked before memory is taken. |
| **Depth** | Tags, bookmarks and page elements nest at most 256 deep, and a loop ends the walk. |
| **Time** | A conversion stops when its host interrupts it. |
| **Output** | No JavaScript is ever written into a document. |
| **Applications** | They listen on this machine only, and refuse requests that come from another site. |
| **Network** | The engine makes no network call and holds no key. |

The limits are listed in [FORMAT, § A6](doc/FORMAT.md#a6-reading-contract), and tested with hostile files at each push (gates `BOUNDS` and `HOSTILE`).

## Supported versions

Fixes land on `main` and in the next release. Older releases are not patched.
