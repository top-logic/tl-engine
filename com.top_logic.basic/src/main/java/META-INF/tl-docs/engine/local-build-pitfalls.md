---
description: Read when a local build succeeds but the result is wrong - a NoSuchMethodError at runtime after a signature change or a branch switch (stale classes in target/classes), or new and renamed configuration properties without entries in messages_en.properties ("Unable to find javadoc", the TLDoclet did not run).
order: 25
---

# Local build pitfalls

A local `mvn install` can report BUILD SUCCESS and still leave a state that does not match the sources. Two cases are not caught by `.claude/scripts/rebuild-stale.sh` either.

## Stale classes after a signature change

The compiler of the build decides by modification time which sources to compile. When the signature of a method or constructor changes in one module, a caller in a dependent module whose source is unchanged is not compiled again. If the old call still fits the changed class at source level (e.g. it passes `null`, which binds to either signature), nothing fails at build time, and the old `.class` of the caller throws a `NoSuchMethodError` at runtime.

The same happens after a branch switch: a running application loads the reactor modules from `target/classes`, which may still be compiled against the other branch.

To repair it:

1. Find the callers compiled against the old signature:

   ```bash
   grep -rl -a --include=*.class -F '<fragment of the old descriptor>' */target/classes
   ```

2. Delete the `target/classes` of these modules and build them together with `mvn install -pl <modules>`.
3. Restart the application.

`javap -c` on the class of the caller, compared with the signatures in the jar of the providing module, shows which descriptor the caller expects.

## Missing messages: the doclet needs `javadoc` in the JVM of Maven

The `TLDoclet` generates the entries of `messages_en.properties` (see [internationalization](doc:i18n)). The `maven-javadoc-plugin` that runs it looks for the `javadoc` tool in `JAVA_HOME` or in the `java.home` of the JVM running Maven, never on the `PATH`. With a Java installation that is only a runtime, the plugin logs an error that does not fail the build, and new or renamed configuration properties get no entries in the `messages_*.properties`.

Run Maven with a full JDK. To check a build log:

```bash
grep -c "Unable to find javadoc" <build log>     # must be 0
```
