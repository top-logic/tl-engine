---
description: Read when changing how the engine build translates texts with DeepL, or when adding or correcting a term of the engine glossaries - the files tl-parent-core/internal/glossaries/tl-en-de.tsv and tl-de-en.tsv, their format, the property tl.javadoc.glossaries with file and name specifications, the upload under a checksum name, the deletion of outdated glossaries (glossaryMaxAgeDays), and the errors for a glossary that cannot be used.
order: 45
---

# DeepL glossaries of the engine

The build translates the generated English message resources (goal `translate`) and the help pages
(goal `translate-help`, described in the article `view-layer/application-help` of `tl-layout-view`)
with DeepL. A glossary fixes the translation of the engine's own terms, e.g. `attribute` to
`Attribut` instead of `Eigenschaft`. The glossaries of the engine are maintained in the engine
repository:

| File | Direction |
|------|-----------|
| `tl-parent-core/internal/glossaries/tl-en-de.tsv` | English to German |
| `tl-parent-core/internal/glossaries/tl-de-en.tsv` | German to English |

## Format

A glossary file is UTF-8 encoded text in tab-separated values format, one entry per line: the
source term, a tab, the translation. Each line has exactly these two columns, without empty lines,
and each source term occurs once. The test `TestEngineGlossaries` of `com.top_logic.basic` checks
these rules.

```
attribute	Attribut
component	Komponente
```

DeepL matches a source term case-sensitively: an entry for `theme` does not apply to `Theme`.

## Use in the build

The property `tl.javadoc.glossaries` of `tl-parent-core-internal` lists the glossary of each
translation direction, separated by semicolons:

```xml
<tl.javadoc.glossaries>
	de:en:${maven.multiModuleProjectDirectory}/tl-parent-core/internal/glossaries/tl-de-en.tsv;
	en:de:${maven.multiModuleProjectDirectory}/tl-parent-core/internal/glossaries/tl-en-de.tsv
</tl.javadoc.glossaries>
```

A specification has the form `source:target:glossary`:

- **A file** (`.tsv`): before the first translation in its direction, the goal makes sure that DeepL
  has the glossary under the file name extended by a checksum of its contents, e.g.
  `tl-en-de-3f9a2c1e`. If DeepL has no glossary of this name, the goal uploads the file and logs
  `Created glossary tl-en-de-3f9a2c1e(...)`; otherwise it logs `Using glossary ...`. No other
  glossary is replaced, so every build translates with exactly the glossary of its sources, and
  builds of branches with different glossaries do not interfere. A relative path is resolved
  against the base directory of the module.
- **A name**: a glossary maintained at DeepL under this name, used as it is. The goal
  `upload-glossary` uploads such a glossary under the name of its file, replacing a glossary of
  the same name.

## Outdated glossaries

A changed glossary file leaves the glossary of its earlier contents at DeepL. The goal deletes
glossaries of the same file name with a checksum that are older than a number of days, 30 by
default, set with the property `tl.deepl.glossaryMaxAgeDays`. A glossary deleted this way that a
build of an older branch still needs is uploaded again by that build. Glossaries without a
checksum in their name are never deleted.

## Errors

A configured glossary that cannot be used fails the translation instead of translating without it:
a glossary file that does not exist (the message names its path), a glossary that cannot be
uploaded, and a glossary given by name that DeepL does not have.

Without a DeepL key, or with `tl.javadoc.skipTranslate=true`, nothing is translated and DeepL is not
contacted, so a glossary file is not even read. A local build without key therefore does not
notice a missing glossary file; the build with key does.

## Changing a glossary

Edit the `.tsv` file and commit it with the change that needs the term. The next build with
DeepL key uploads the new contents under their checksum name and uses it. Texts that are already
translated are not translated again; correct a German message in `messages_de.properties` by hand,
see [internationalization](doc:i18n).
