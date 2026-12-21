---
description: Read when a knowledge-base query, a deletion or a commit is slow on a specific DBMS, or before choosing the database of an application - H2 IN lists and the BRANCH index column (branch-last), the referrer queries of object deletion, DBHelper.getMaxSetSize chunking, OR queries on MySQL, the commit order for MySQL, the FLEX_DATA primary key on PostgreSQL, MS SQL Server tuple rewriting and row versioning (READ_COMMITTED_SNAPSHOT, enable-row-versioning, mssql_enable_row_versioning, the error "Failed to switch on the database option" in the log), commit-warn-time / refetch-log-time and the LoggingDataSourceFactory.
order: 30
---

# Database-specific behaviour of the generated SQL

The knowledge base does not hand-write SQL. It builds statements from its schema and passes them
through an SQL dialect, a subclass of `DBHelper` in `com.top_logic.basic.sql`. Some of the
resulting statements meet limits of a particular DBMS. This article lists the known ones, so that a
slow query can be recognized as a property of the generated SQL on that DBMS.

## Dialects

| DBMS | Dialect | Configuration file |
|---|---|---|
| H2 | `H2Helper` | `db-h2.config.xml`; places the branch column last by default (see below) |
| MySQL / MariaDB | `MySQLHelper` | `db-mysql.config.xml` |
| PostgreSQL | `PostgreSQLHelper` | `db-postgresql.config.xml` |
| Oracle | `Oracle12Helper` (Oracle 12 and later) | `db-oracle.config.xml` |
| MS SQL Server | `MSSQLHelper`, `MSSQLHelper90` | `db-mssql.config.xml` |
| DB2 | `DB2Helper` | `db-db2.config.xml` |
| MS Access | `MSAccessHelper` | – |

The files lie in `com.top_logic.basic/src/main/webapp/WEB-INF/conf/` and configure the `default`
pool of the `ConnectionPoolRegistry`; a deployment selects one through its `metaConf.txt`. A pool
without a `<sql-dialect>` (as in `db-postgresql.config.xml`) gets its dialect from the JDBC driver
name and database version (`DBHelper.inspectDialect`). With `adjust-from-connection` (default
`true`) a configured dialect adjusts its settings from the connection; `MySQLHelper` also picks its
variant from the `sql_mode` there.

## H2: an IN list seeks an index only on its first column

**Symptom.** Deleting a few hundred objects in one transaction takes many seconds on H2, and the
time grows with the size of the tables that reference the deleted type, not with the number of
referrers. Trac #29876 measured 21.1 s / 7.5 s / 8.8 s for `KnowledgeBase.deleteAll` of 402 / 385 /
339 root objects in a composition-heavy model.

**Mechanism.** Before an object is deleted, `ReferenceDeletionHelper` looks for the objects that
reference it with the deletion policy `DELETE_REFERER`. The queries come from
`DBKnowledgeBase.anyRefereesQuery`, built by `Expressions.createMonomorphicQueriesForTypeAndAttribute`:
one query per referrer type and reference attribute, each searching all branches
(`BranchParam.all`). For several deleted objects the condition is
`KnowledgeReferenceStorageImpl.getReferenceInSetExpression`, an `inSet` of the reference against a
set parameter. The SQL translation (`ExpressionEvaluator.visitInSet`) compares the reference as a
row value of branch, revision and identifier (`ReferenceSymbol.newTuple`) against one row per
deleted object. The ticket recorded this statement for the link table `HAS_STRUCTURE_CHILD`:

```sql
SELECT ... FROM "HAS_STRUCTURE_CHILD" "t0"
WHERE ("t0"."REV_MAX" >= 9) AND ("t0"."REV_MIN" <= 9)
  AND ("t0"."BRANCH",9,"t0"."SOURCE_ID") IN ((1,9,69656), (1,9,69335), ...)
```

The reference index exists, but with the default `DefaultIndexColumnsStrategy` of a database with
branches every index starts with `BRANCH`:
`HAS_STRUCTURE_CHILD_SOURCE (BRANCH, SOURCE_ID, META_ATTRIBUTE_ID, REV_MAX)`.

**DBMS rule.** H2 (2.5.252, `org.h2.index.IndexCursor.canUseIndexFor`) uses a single-column IN
list for an index seek only if the column is the first column of the index:

> The first column of the index must match this column, or it must be a VIEW index (where the column
> is null).

A row-value IN list is used only if its columns are exactly the columns of the index, in order.
Here H2 seeks `BRANCH IN (1, 1, ...)`, which matches every row, and checks the IN set row by row:
`scanCount` equals the table size. Splitting the condition into `BRANCH = 1 AND SOURCE_ID IN (...)`
does not help either, the seek stays on `BRANCH = 1`. With an index `(SOURCE_ID, BRANCH)` the same
generated statement seeks on `SOURCE_ID IN (...)`. The cost multiplies: the deletion cascades level
by level, and each level runs these queries again for every referrer type.

By the same rule, the bulk load of flex attributes cannot seek on its IN list: `AbstractFlexDataManager`
selects `IDENTIFIER IN (...)` after equality conditions on `BRANCH` and `TYPE`, and `IDENTIFIER` is
not the first column of the `FLEX_DATA` primary key `(BRANCH, IDENTIFIER, ATTR, REV_MAX)`. The bulk
load of objects by their identifiers and the navigation of associations for a list of objects meet
the same limit on the primary key `(BRANCH, IDENTIFIER, REV_MAX)` and the reference indexes.

**What an application can do.** Take `BRANCH` out of the front of the keys:

- The type system option `branch-last` moves `BRANCH` behind the identifying columns of all primary
  keys, reference indexes, declared indexes and `FLEX_DATA`, e.g. `HAS_STRUCTURE_CHILD_SOURCE
  (SOURCE_ID, META_ATTRIBUTE_ID, BRANCH, REV_MAX)`, see [table layout](doc:persistency/table-layout).
  H2 then seeks on the IN list: in `TestBranchLastH2IndexUsage`, the referrer search for 20 of 300
  objects reads 21 instead of 301 rows of the association table, and the bulk loads by identifier
  read only the requested rows. On H2 the option is on by default: without a configured value,
  `H2Helper.seeksInListOnFirstIndexColumnOnly()` decides, and an existing H2 database is converted
  at its next start.
- An application that does not use branches runs single-branch
  (`top-logic.singleBranch.config.xml`); its tables have no `BRANCH` column at all. With the
  single-branch configuration, the deletions measured above took 2.3 s / 0.9 s / 0.8 s instead of
  21.1 s / 7.5 s / 8.8 s (Trac #29877), see [branches](doc:persistency/branches).

Both options can be changed for an existing database; the tables are converted at the next start.

## MySQL: OR over several reference columns

**Mechanism.** A referrer type with several reference attributes to the target type could be
searched with one query that ORs the reference conditions. `Expressions` still contains that
variant, unused, with the reason:

> Create one query for each type which checks all References for that type. This results in
> OR-SQL's which can not be handled by MySQL (5.1) with good performance (wrong indexes are used).

The live variant `createMonomorphicQueriesForTypeAndAttribute` issues one query per reference
attribute and concatenates their results (`ConcatenatedCompiledQuery`, which executes the queries
one after the other). A deletion therefore runs *types × reference attributes × chunks* statements,
each of which can use the index of its own column.

**What an application can do.** An own query whose `or` combines conditions on different indexed
columns meets the same weakness of the MySQL optimizer. Split it into one query per column and
concatenate the results.

## MySQL: large commits are sorted

`DefaultDBContext` sorts the new, changed and removed objects of a commit before it writes them
(`toPrimaryKeyOrder`, comparators in `PrimaryKeyOrder`): first by type name, then by the values of
the primary key of the type. The writes then go to the database grouped by type, each group in
primary-key order. The reason in the JavaDoc:

> Sorting is crucial for helping MySQL to perform well on large commits (> 30000 objects).

There is nothing to configure; the note explains why a commit spends time before its first
statement.

## PostgreSQL: the FLEX_DATA primary key

Attributes without a column of their own live in `FLEX_DATA` (see
[type systems](doc:persistency/type-systems)). Its primary key is `(BRANCH, IDENTIFIER, ATTR,
REV_MAX)`, `(IDENTIFIER, ATTR, BRANCH, REV_MAX)` with `branch-last`, and without `BRANCH` in a
single-branch database. `AbstractFlexDataManager` explains why `REV_MAX` is not moved forward,
although that would cluster the rows of the current revision:

> Even if it sounds appealing to move the REV_MAX column more to the start of the index to bring rows
> for the current revision more close together, this is not advisable, since optimizers of some DBs
> (including PostgreSQL) then do not consider this index for the most frequent queries for attribute
> load. [...] Here, the REV_MAX column only occurs in a range condition. [...] this may prevent the
> optimizer from using this index at all preferring a full-table-scan.

The attribute load is `branch = ? and type = ? and identifier = ? and rev_min <= ? and rev_max >= ?`.
A column that is only constrained by a range belongs behind the columns constrained by equality;
the same holds for an index an application defines for its own tables.

## IN lists are chunked per dialect

`DBHelper.getMaxSetSize()` is the largest set the engine puts into one `IN (...)`: 1000, and 999 in
`OracleHelper`. Bulk operations over a set of objects split the set into chunks of this size,
among them `DBKnowledgeBase.getAnyReferer`, `ReferenceDeletionHelper`, the refetch of changed
objects, `BulkIdLoad` and the flex attribute load of `AbstractFlexDataManager`. An operation over
*n* objects therefore runs *n* / 1000 statements per query.

A statement with a set parameter is not a prepared statement: `SQLQuery.toSql` compiles it with the
`DirectStatementBuilder`, which writes the values of each call into the SQL text. On MS SQL Server
(`MSSQLHelper`), `MSSQLTupleRewriter` additionally rewrites a row-value IN list into an `OR` of
equality comparisons, one per value.

A separate setting is the JDBC fetch size of the flex attribute bulk load,
`AbstractFlexDataManager$Config` `fetch-size`, 10000 in `top-logic.config.xml`.

## MS SQL Server: row versioning

**Symptom.** The application start takes about 20 seconds longer and the log contains the error
`Failed to switch on the database option READ_COMMITTED_SNAPSHOT`, or requests that only read wait
for the end of a writing transaction.

**Mechanism.** The engine relies on readers that see the last committed state: they neither wait for
a transaction that is changing a row nor miss that row. MS SQL Server offers this only with the
database option `READ_COMMITTED_SNAPSHOT`. `MSSQLHelper.prepareDatabase` therefore checks the option
at startup, before the connection pool hands out its first connection, and switches it on if it is
off. The database keeps the setting, so later starts find it on and change nothing.

**DBMS rule.** Switching the option on has two preconditions:

- The database user is a member of the role `db_owner`.
- No other connection to the database is open, not even an idle one. Such a connection may belong to
  another cluster node, an administration tool, or another connection pool, e.g. one of the
  application server that the application uses through JNDI. MS SQL Server gives up after about
  20 seconds.

If switching fails, the application starts nevertheless, but its readers wait for writers. The
engine tries again at each start. The logged error contains the command that an administrator has to
execute once, while the application is stopped and no other connection to the database is open:

```sql
ALTER DATABASE [<database>] SET READ_COMMITTED_SNAPSHOT ON;
```

**What an administrator has to know.**

- This query tells whether the option is on (`1`) or off (`0`):

  ```sql
  SELECT name, is_read_committed_snapshot_on FROM sys.databases;
  ```

- With the option, MS SQL Server keeps the former versions of changed rows in the version store in
  `tempdb`, so `tempdb` needs space for the changes of long-running transactions. The space in use by
  database:

  ```sql
  SELECT DB_NAME(database_id), reserved_space_kb FROM sys.dm_tran_version_store_space_usage;
  ```

**Configuration.** The environment variable `mssql_enable_row_versioning=false` keeps the engine from
changing the option. It sets the alias `%MSSQL_ENABLE_ROW_VERSIONING%`, which `db-mssql.config.xml`
uses for the property `enable-row-versioning` of the dialect (default `true`). An application that
configures a pool of its own sets the property there:

```xml
<sql-dialect class="com.top_logic.basic.sql.MSSQLHelper"
	enable-row-versioning="false"
/>
```

The property does not switch the option off in the database. As long as the option is off there,
readers wait for writers, and each start logs a warning with the command above.

## Other dialect notes

- **MS SQL Server** does not change the type of a column that is part of an index (error 5074).
  `MSSQLHelper.appendChangeColumnType` drops and re-creates such indexes around the change; a
  column in a primary key or unique constraint still cannot change its type, so a migration that
  changes it fails there.
- **PostgreSQL and Oracle** compare non-binary strings case-insensitively only with preparation
  (the collation `tl_ci`, `NLS_COMP`/`NLS_SORT`); an existing PostgreSQL database needs the
  `RecollateStringColumnsProcessor`, see
  [the upgrade runbook](doc:upgrade-7.11-to-8.0#82-postgresql-and-oracle-case-insensitive-collation-mandatory-on-those-databases).
- **MySQL** accepts at most 2^16 - 1 parameters per statement; `DBHelper` limits a batch to
  `max-number-batch-parameter` (default 60000).

## How to look

**Knowledge base log.** `KnowledgeBaseConfiguration` (in `top-logic.config.xml`) has two thresholds
in milliseconds:

| Property | Default | Logs |
|---|---|---|
| `commit-warn-time` | 5000 | a warning `Long running commit (revision ... lasting ...)` with a stack trace (`DefaultDBContext`), and an info if waiting for the commit number took longer |
| `refetch-log-time` | 500 | an info `Refetched N objects in ...` when loading the changes of other cluster nodes took longer (`DBKnowledgeBase`) |

**Statement log.** `LoggingDataSourceFactory` wraps the data source of a pool in a
`LoggingDataSourceProxy`, which writes the executed statements to the application log, aggregates
similar statements (`logAggregate`) with call count, times and row counts, and logs the stack trace
of the caller (`logStacktrace`). `db-logging.config.xml` sets it up for the `default` pool; the
logging only runs with `<enableOnStartup>true</enableOnStartup>` in the `<data-source>`, which that
file does not set. A statement is logged as a
warning instead of an info above `warnThresholdCallCount` calls or `warnThresholdMillis` (defaults
50 and 500) between two flushes; `ignorePattern` excludes callers by a stack-trace pattern.

**H2.** H2 itself shows how it runs a statement: `EXPLAIN ANALYZE <statement>` prints the chosen
index, the index condition and the `scanCount`; after `SET QUERY_STATISTICS TRUE` the table
`INFORMATION_SCHEMA.QUERY_STATISTICS` collects the statements the application executes with their
execution times. An index condition that names only `BRANCH` and a `scanCount` near the table size
is the pattern of the first section.
