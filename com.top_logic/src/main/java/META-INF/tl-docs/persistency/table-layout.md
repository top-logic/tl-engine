---
description: Read before choosing the column order of primary keys and indexes, or before changing branch-last or multiple-branches for an application whose database already exists - the type system option branch-last (IDENTIFIER, BRANCH, REV_MAX), its default from the SQL dialect (on for H2, DBHelper.seeksInListOnFirstIndexColumnOnly) and why H2 needs it, the explicit value in the stored schema, its relation to the DefaultIndexColumnsStrategy options, the FLEX_DATA primary key, and the automatic conversion of existing tables at startup (AlignTableLayoutProcessor, align-table-layout) with its preconditions.
order: 25
---

# Table layout: branch position and conversion

Two options of a type system determine how the tables are built from the table declarations:
`multiple-branches` decides whether the tables carry a `BRANCH` column at all (see
[branches](doc:persistency/branches)), `branch-last` decides where that column stands in the
primary keys and indexes. Both can be changed for an existing database: the engine converts the
tables when the application starts.

## The option `branch-last`

`branch-last` is an attribute of the type system (`SchemaConfiguration.getBranchLast()`). Without
a value, the SQL dialect of the database decides (`DBHelper.seeksInListOnFirstIndexColumnOnly()`):
on H2 the branch column is placed last, on all other databases it leads the keys. An application
overrides the dialect by setting the attribute on its type system:

```xml
<config config:interface="com.top_logic.basic.db.schema.setup.config.ApplicationTypes">
	<type-systems>
		<type-system name="Default"
			branch-last="false"
		/>
	</type-systems>
</config>
```

The type system list is keyed by `name`, so this partial entry only sets the flag of the `Default`
type system that the modules declare elsewhere, the same way `top-logic.multipleBranches.config.xml`
sets `multiple-branches`.

The schema stored in the database (see [the stored schema](doc:persistency/type-systems#the-stored-schema))
always contains the effective value: the engine resolves it against the database before storing
the schema (`SchemaSetup.withExplicitLayout()`, called by `KBSchemaUtil.storeSchema()`). A stored
schema without the attribute - written before the option existed - describes tables with the branch
in front (`DEFAULT_BRANCH_LAST_ATTRIBUTE`), on every database. An existing H2 database therefore
differs from the configuration at its next start and is converted to the branch-last layout, see
[conversion](#conversion-of-an-existing-database); databases of all other DBMS stay unchanged.

Without the option, the branch leads every key. With `branch-last="true"`, the branch column moves
directly before the revision column `REV_MAX` (or to the end of a key without one); all other
columns keep their order:

| Key | Default | `branch-last="true"` |
|---|---|---|
| Primary key of an object table | `BRANCH, IDENTIFIER, REV_MAX` | `IDENTIFIER, BRANCH, REV_MAX` |
| Index of a reference | `BRANCH, <REF>_ID, REV_MAX` | `<REF>_ID, BRANCH, REV_MAX` |
| Declared index (not `custom`) | `BRANCH, <declared columns>, REV_MAX` | `<declared columns>, BRANCH, REV_MAX` |
| Declared index with `custom="true"` | declared order | declared order |
| `FLEX_DATA` primary key | `BRANCH, IDENTIFIER, ATTR, REV_MAX` | `IDENTIFIER, ATTR, BRANCH, REV_MAX` |

A reference with a branch column of its own (`<REF>_BRC`, see [branches](doc:persistency/branches))
has that column in its index instead of the `BRANCH` of the table. In a single-branch database
the tables have no `BRANCH` column, so the option changes none of these keys.

### Why the option exists

A DBMS with index prefix compression (Oracle) stores a leading column only once per index block;
a `BRANCH` column in front costs almost nothing there, which is why it stays the default. Other
DBMS use an `IN` list only on the first column of an index, or behind columns that the query fixes by
an equality condition. H2 is one of them. This hits the search for the referrers of deleted objects
(`ReferenceDeletionHelper`, `DBKnowledgeBase.anyRefereesQuery`): it searches with a list of row values
that contain the branch. With `BRANCH` in front, H2 seeks on the branch alone, matches every row of
the trunk and checks the list row by row. Queries that select a single branch with `BRANCH = ?` and a
list of identifiers (the bulk load of objects and of flex attributes, the navigation of associations
for a list of objects) use the index with both column orders.

With `branch-last="true"`, the identifier is the first index column and H2 seeks on the `IN` list.
`TestBranchLastH2IndexUsage` shows the effect: the referrer search for 20 of 300 objects reads
301 rows of the association table with the branch in front and 21 rows with the branch last.
The mechanism and the measured deletion times are described in the
[database notes](doc:persistency/database-notes#h2-an-in-list-of-row-values-seeks-only-the-first-index-column).
Since deleting objects from larger tables is slow on H2 without the option, `H2Helper` switches it on by default; no
configuration is needed. Because the default follows the database and not a configuration file,
the knowledge base tests of the engine, which run on H2 by default, use the branch-last layout,
while the same tests on the other databases use the branch-first layout.
`TestBranchFirstKnowledgeBase` runs a selection of them with the branch-first layout on the
default database.

### Relation to the options of `DefaultIndexColumnsStrategy`

`DefaultIndexColumnsStrategy`, the index strategy of `Item`, has its own options (see
[branches](doc:persistency/branches#index-options-of-defaultindexcolumnsstrategy)), set per
declaration of `Item`:

| | Applies to |
|---|---|
| `branch-after-custom-columns` | Declared indexes generated by the strategy only. |
| `branch-last` | Primary keys, reference indexes, declared indexes generated by the strategy, `FLEX_DATA`. |

In a type system with `branch-last="true"` the strategy places the branch behind the declared
columns regardless of `branch-after-custom-columns`. The exclude options
(`exclude-branch-from-non-unique-indices`, `exclude-revision-from-non-unique-indices`) are
independent of `branch-last`. Changing a strategy option is not converted at
startup; it takes effect only for a database created afterwards.

## The `FLEX_DATA` primary key

`FLEX_DATA` holds one row per object and attribute (see
[type systems](doc:persistency/type-systems)). Its primary key is `(BRANCH, IDENTIFIER, ATTR,
REV_MAX)`, or `(IDENTIFIER, ATTR, BRANCH, REV_MAX)` with `branch-last`; `BRANCH` is missing in a
single-branch database. The column `TYPE` is still stored but is not part of the key, since an
object identifier is unique across all types. `REV_MAX` comes last because the attribute load
constrains it only by a range (see
[database notes](doc:persistency/database-notes#postgresql-the-flex_data-primary-key)). The
journal tables of `FlexJournalManager` keep their key with `TYPE`. The engine creates `FLEX_DATA`
with this key; an existing `FLEX_DATA` table keeps the key it was created with until a
[conversion](#conversion-of-an-existing-database) rebuilds it.

On a DBMS with key compression, the leading key columns up to `IDENTIFIER` are compressed: the
branch and the identifier by default, the identifier alone with `branch-last`.

## Conversion of an existing database

The knowledge base boots on the schema stored in the database (`TL_PROPERTIES`, see
[the stored schema](doc:persistency/type-systems#the-stored-schema)). At startup,
`MigrationService.executeAutomaticSchemaMigrations` (the automatic schema update, which is skipped
in dry-run mode and with `tl_noAutomaticalDatabaseSetup`) compares `branch-last` and
`multiple-branches` of the stored schema with the configured ones (for `branch-last` the
configured value, or the default of the SQL dialect without one). If one of them differs, it runs
the `AlignTableLayoutProcessor` (tag `align-table-layout`) before it creates the tables of new
types:

1. It computes the table definitions of all stored types twice, with the stored and with the
   configured options. The type definitions stay as stored; the `_branch` attribute follows
   `multiple-branches` when the types are created (see
   [a single branch](doc:persistency/branches#a-single-branch)).
2. For every existing table whose definition differs, it
   - drops the primary key and the indexes whose columns change,
   - adds missing branch columns (`BRANCH`, `<REF>_BRC`) and fills them with the trunk (`1`), when
     switching to `multiple-branches="true"`. A reference branch column gets the value the knowledge
     base stores there: `0` for an empty reference, and a marker for a reference with
     `history-type="mixed"` to a current object, which follows the branch of its row,
   - drops the branch columns, when switching to `multiple-branches="false"`,
   - creates the primary key and the indexes in their configured column order.
3. It stores the schema with the new options in `TL_PROPERTIES`, so the next start finds no
   difference.

Other differences between the stored and the configured schema - changed declarations, changed
index strategy options - are not applied, see
[changing the schema](doc:persistency/type-systems#changing-the-schema-of-an-existing-database).

**Preconditions.**

- Dropping the branch columns requires that the database contains only the trunk: the table
  `Branch` has no other branch, and no dropped branch column holds another branch (the values of empty
  references and references to current objects described above are none). Otherwise the
  processor changes nothing and startup fails with an error naming the tables, columns and branches
  found.
- Switching `multiple-branches` only changes the flag: an application that needs branches adds
  `top-logic.multipleBranches.config.xml` (or sets the flag in its own configuration), one switching
  back to a single branch removes it.

**Database specifics.**

- A table whose primary key cannot be changed in place is rebuilt by copy: on Oracle, a table
  stored along its primary key (an index-organized table, such as `FLEX_DATA`) is copied into a new
  table with the configured key, which then replaces the old one. All other tables are changed in
  place.
- On Oracle and MySQL every DDL statement commits implicitly. If the conversion fails half way,
  the tables converted so far stay converted while the stored schema still describes the old
  layout. Back up the database before the first start with changed options.

**Order.** Pending migration scripts run first and work on the tables in the stored layout; the
conversion afterwards also covers the tables these scripts created.
