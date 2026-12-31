---
description: Read before declaring database tables for an application or changing them on an existing database - the type system (ApplicationTypes, <type-system name="Default">, <declaration resource="webinf://kbase/...Meta.xml">), table declarations (<metaobject>, <mo_attribute>, <reference>), the <table> annotation and column versus FLEX_DATA storage, the annotation <with-db-columns> that derives the database columns of properties from the model (default of a type, column name, size) and stores single references and compositions in columns instead of a link table, the annotation <with-db-index> that requests a database index for the column of an attribute to speed up the search for objects by its value (index size limits per database, the warning about an index that is not possible in other databases, <size-constraint>, max-index-size), where binary attributes (tl.core:Binary) are stored and why a Blob column in an object table suits small values only, the schema stored in TL_PROPERTIES, what happens on an existing database when <with-db-columns>, its name, <with-db-index>, a size constraint or the name of a property or reference changes, and which schema changes are automatic and which need a *.migration.xml, and the startup log entries about properties without a column and about tables that differ from their definition.
order: 10
---

# Type systems: tables, declarations and schema changes

The knowledge base stores objects in tables that are declared in configuration. The model adds columns to these tables only where the annotation `<with-db-columns/>` requests them. This article describes where the tables are declared, how a model attribute ends up in a column or in the generic attribute table, which schema the knowledge base actually boots on, and what happens when a declaration changes on an existing database.

## The type system

The tables of the knowledge base form a *type system*: a named set of table declarations, low-level tables and programmatic type providers. Type systems are configured in the `ApplicationTypes` configuration (`com.top_logic.basic.db.schema.setup.config.ApplicationTypes`), keyed by name. The engine declares the type system `Default` in `top-logic.config.xml` of `com.top_logic` (trimmed):

```xml
<config config:interface="com.top_logic.basic.db.schema.setup.config.ApplicationTypes">
	<type-systems>
		<type-system name="Default" class="com.top_logic.knowledge.service.TypeSystemSetup">
			<declarations>
				<declaration resource="webinf://kbase/BasicMeta.xml"/>
				<declaration resource="webinf://kbase/PersonMeta.xml" />
				...
			</declarations>
			<schemas>
				<schema name="lock" resource="schema://lock.schema.xml"/>
				<schema name="cluster" resource="schema://cluster.schema.xml"/>
				<schema name="journal" resource="schema://journal.schema.xml"/>
			</schemas>
			<providers>
				<provider name="basic">
					<impl class="com.top_logic.knowledge.service.db2.BasicTypeProvider" />
				</provider>
				...
			</providers>
			<data>
				<definition resource="webinf://kbase/KBDataUnit.xml"/>
				<definition resource="webinf://kbase/KBData.xml"/>
			</data>
		</type-system>
	</type-systems>
</config>
```

| Property | Defined in | Meaning |
|---|---|---|
| `name` | `SchemaConfiguration` | Name of the type system, default `Default`. |
| `declarations` | `SchemaConfiguration` | `<declaration resource="…"/>` entries, each a table declaration file (`*Meta.xml`, see below). |
| `schemas` | `SchemaConfiguration` | `<schema name="…" resource="schema://…"/>` entries: low-level tables that are not object types (locks, cluster state, journal, `TL_PROPERTIES`). |
| `providers` | `SchemaConfiguration` | `TypeProvider`s that create types programmatically. |
| `contributors` | `SchemaConfiguration` | `SchemaContributor`s that add table declarations to the resolved configuration, after the `declarations` are read. `com.top_logic.element` registers `ModelSchemaContributor`, which adds the [columns requested by the model](#columns-derived-from-the-model). |
| `multiple-branches` | `SchemaConfiguration` | Whether the tables support branches other than trunk. tl-core sets `false` for the type system `Default`; without a value, `true`. See the article on branches of this chapter. |
| `branch-last` | `SchemaConfiguration` | Whether the branch column follows the identifying columns in primary keys and indexes instead of leading them; without a value, the SQL dialect decides (`true` on H2, `false` on all other databases); a set value overrides the dialect. See [table layout](doc:persistency/table-layout). |
| `data` | `TypeSystemConfiguration` | `<definition resource="…"/>` entries: initial objects imported once, when the database is created. |

The configuration is a typed-configuration list keyed by `name`, so every module adds to the same type system from its own configuration file instead of redefining it. `com.top_logic.element` adds its declarations in `ElementConf.config.xml`, `com.top_logic.basic.db.schema` adds the `TL_PROPERTIES` table in `basicDbSchemaConf.config.xml`:

```xml
<type-system name="Default">
	<declarations>
		<declaration resource="webinf://kbase/StoredInfoMeta.xml" />
		<declaration resource="webinf://kbase/ElementMeta.xml" />
		...
	</declarations>
</type-system>
```

The knowledge base names its type system with the `KnowledgeBaseConfiguration` property `type-system`, default `Default`. The engine configures one knowledge base `Default` (`KnowledgeBaseFactory` in `top-logic.config.xml`), so an application adds its tables to the type system `Default`.

When the knowledge base starts, `SchemaSetup.resolve()` reads all declaration files and merges them into one configuration whose `meta-objects` hold every table declaration, and applies the `contributors` to it; the `schemas` are resolved into `additional-tables`. This resolved configuration is what is stored in the database (see [The stored schema](#the-stored-schema)).

## How an application contributes tables

An application created from the archetype `tl-archetype-app` ships the pattern already:

- `WEB-INF/kbase/<app>Meta.xml` - the application's table declarations, initially an empty `<objectlist>` with a commented-out example (and a `README.md` describing the folder).
- `WEB-INF/conf/<app>.conf.config.xml` - adds the declaration file to the type system `Default` and registers the application as a migration module:

```xml
<services>
	<config service-class="com.top_logic.knowledge.service.migration.MigrationService">
		<instance>
			<modules>
				<module name="${projectName}" />
			</modules>
		</instance>
	</config>
</services>

<configs>
	<config config:interface="com.top_logic.basic.db.schema.setup.config.ApplicationTypes">
		<type-systems>
			<type-system name="Default">
				<declarations>
					<declaration resource="webinf://kbase/${projectName}Meta.xml" />
				</declarations>
			</type-system>
		</type-systems>
	</config>
</configs>
```

The configuration file is loaded because `WEB-INF/conf/metaConf.txt` lists `<app>.conf.xml`: for every entry of `metaConf.txt` the typed companion `<name>.config.xml` is loaded as well (`MultiProperties.typedConfigName`). Files in `WEB-INF/autoconf/` ending in `.config.xml` are loaded without being listed.

An application that keeps all its objects in the tables the engine provides (`GenericObject`, the association tables) needs no declaration of its own; the file is there for the tables it adds.

### The database connection

Which database the knowledge base connects to is configured separately, in the connection pool `default` of the `ConnectionPoolRegistry`. `com.top_logic.basic` ships `db-default.config.xml` (pool sizes) and one file per database: `db-h2`, `db-mysql`, `db-postgresql`, `db-oracle`, `db-mssql`, `db-db2`, `db-jndi` (each a `.xml` with aliases and a `.config.xml` with the data source). The application's `metaConf.txt` lists `db-default.xml`, the deployment's `metaConf.txt` adds the database - in the archetype `deploy/local/webapp/WEB-INF/conf/metaConf.txt` lists `db-h2.xml`. The connection parameters come from environment variables or system properties named in the aliases, for example `postgresql_host`, `postgresql_database`, `postgresql_user` in `db-postgresql.xml`. The password is a [named secret](doc:credentials/secret-stores) (`h2_passwd`, `postgresql_passwd`, ...) without default; a local development deployment gets the password of its H2 database from `devel-secrets.xml` (see [development secrets](doc:credentials/secret-stores#development-secrets)). The pool's `sql-dialect` (set in the database file, or guessed from the JDBC metadata when not given) translates the platform-independent declarations into the SQL of that database, so the same table declarations run on every supported database.

## Table declarations (`*Meta.xml`)

A declaration file lists tables (`<metaobject>`) and link tables (`<association>`) with their columns. A real example, `DemoTypesMeta.xml` of the demo application:

```xml
<objectlist xmlns="http://www.top-logic.com/ns/meta/5.8">
<metaobjects>

<metaobject object_type="MOKnowledgeObject" object_name="DemoTypes" abstract="false" super_class="StructuredElement">
	<attributes>
		<mo_attribute att_name="stringLengthConstraint" att_type="String" mandatory="false" db_size="10"/>
		<reference att_name="inlineReference"
			target-type="DemoTypes"
			mandatory="false"
			history-type="current"
			deletion-policy="clear-reference"
		/>
		...
	</attributes>
</metaobject>

<association super_class="hasWrapperAttValueBaseAssociation" object_name="hasDemoTypesCAttValue" />

<metaobject object_type="MOKnowledgeObject" object_name="DemoUnversioned" abstract="false" super_class="GenericObject" versioned="false"/>

</metaobjects>
</objectlist>
```

A table that stores model objects derives from `TLObject` (directly or through `GenericObject`, `StructuredElement`, …); it inherits the system columns (`BRANCH`, `IDENTIFIER`, `REV_MAX`, `REV_MIN`, `REV_CREATE`, …) and the type reference `tType` that ties each row to its model class.

| Setting | Where | Meaning | Part of the DB layout |
|---|---|---|---|
| `object_name` | `<metaobject>` | Platform-independent table name; the SQL name is derived from it (`MyTable` becomes `MY_TABLE`). | yes |
| `db_name` | `<metaobject>`, `<mo_attribute>` | Explicit SQL name. | yes |
| `super_class` | `<metaobject>` | Table whose columns, primary key and indexes are inherited. | yes |
| `abstract` | `<metaobject>` | Template only, no table is created. | yes |
| `versioned` | `<metaobject>` | `false` keeps no history for the rows of this table; references of objects in it default to the `…Unversioned` link tables. | same columns, but existing rows and links are stored differently |
| `att_name`, `att_type` | `<mo_attribute>` | Column name and value type (`String`, `Integer`, `Long`, `Double`, `Boolean`, `Date`, `Clob`, `Blob`, …). | yes |
| `db_type`, `db_size`, `db_prec` | `<mo_attribute>` | SQL type, size (characters of a string) and precision. | yes |
| `mandatory` | `<mo_attribute>`, `<reference>` | `NOT NULL` column. | yes |
| `binary` | `<mo_attribute>` | Case-sensitive comparison of a string column. | yes |
| `target-type` | `<reference>` | Table (or abstract table) of the referenced objects. | yes |
| `monomorphic` | `<reference>` | `false` adds a `_TYPE` column so that the reference can point into several tables; default `true`. | yes |
| `history-type` | `<reference>` | `current`, `historic` or `mixed`; the latter two add a `_REV` column. | yes |
| `branch-global` | `<reference>` | Reference across branches; adds a branch column in a multi-branch type system. | yes |
| `<primary-key>`, `<index>` (`<mo_index>`) | `<metaobject>` | Primary key and additional indexes, each a list of `<index_part name="…"/>`. | yes |
| `immutable`, `initial`, `hidden` | `<mo_attribute>`, `<reference>` | Checked and used by the knowledge base only. | no |
| `deletion-policy`, `is-container` | `<reference>` | What happens to the reference when its target is deleted, and whether deleting the referrer deletes the target. | no |
| `<annotations>` | `<metaobject>` | Java binding, query builder, key attributes, index column strategy. | no |

Everything marked "yes" is a column, index or table in the database; changing it on an existing database is a schema change (see [Changing the schema of an existing database](#changing-the-schema-of-an-existing-database)). The in-app Developer Guide page *Scheme declaration* (chapter *Database*) describes the declaration format in more detail.

## Column or FLEX_DATA: how a model attribute is stored

A model class names the table its objects are stored in with the `<table>` annotation (`TableName`); a class without one uses the table of its primary generalization, and in the end `GenericObject`:

```xml
<interface name="DemoTypes.All">
	<annotations>
		<table name="DemoTypes"/>
	</annotations>
	...
</interface>
```

Where the value of an attribute is stored is decided by its storage implementation. Without an explicit `<storage-algorithm>` annotation `StorageImplementationFactory` chooses:

| Attribute | Default storage | Stored in |
|---|---|---|
| Property (primitive value) | `primitive-storage` (`PrimitiveStorage`), unless the datatype carries a storage of its own | The column of the same name (or `storage-attribute`) if the object's table declares it; otherwise the generic table `FLEX_DATA`. |
| Reference, multiple, ordered | `list-storage` | A link table chosen by composition, deletion policy, history type and whether the table is versioned: `hasWrapperAttValue`, `hasStructureChild`, `hasWrapperVeto`, `hasHistoricValue`, … and their `…Unversioned` variants. |
| Reference, multiple, unordered | `set-storage` | Same link tables. |
| Reference, single | `singleton-link-storage` | Same link tables. |
| Backward reference | `reverse-storage` | Nothing of its own; computed from the forward reference. |

A link table normally holds the values of many attributes and tells them apart by its column `metaAttribute`. A table holding the values of one attribute only needs no such column: its link storage is marked `monomorphic-table="true"`. If the links of such a table are also written by code of its own, `<filter>` restricts the attribute to the links with the given column values; a link the storage creates gets these values. `tl.folder:WebFolder#ownedContent` reads the links of `hasFolderContent` that mark an ownership (no `linkType`), not the soft links:

```xml
<set-storage monomorphic-table="true" table="hasFolderContent">
	<filter>
		<column name="linkType"/>
	</filter>
</set-storage>
```

A filter column must be a string column whose value does not change after the link is created, and a `<column>` without `value` stands for a column without value.

`PrimitiveStorage` decides column versus `FLEX_DATA` when the attribute is initialized, by asking the knowledge base whether the table has an attribute of that name. `FLEX_DATA` holds one row per object and attribute (`BRANCH`, `TYPE`, `IDENTIFIER`, `ATTR`, the revision range, `DATA_TYPE` and one value column per kind: `LONG_DATA`, `DOUBLE_DATA`, `VARCHAR_DATA`, `CLOB_DATA`). A text of up to 1333 characters is stored in `VARCHAR_DATA`, a longer one in `CLOB_DATA`; the limit is the same on every database. A column is faster to load, to sort and to query and can be indexed; `FLEX_DATA` needs no schema change. A reference is stored in columns with [`<with-db-columns/>`](#references-in-columns), or in a declared column of the object's table with an explicit `foreign-key-storage`:

```xml
<reference name="inlineReference" type="DemoTypes.All" ...>
	<annotations>
		<storage-algorithm>
			<foreign-key-storage
				storage-attribute="inlineReference"
			/>
		</storage-algorithm>
	</annotations>
</reference>
```

A storage set on a datatype applies to every attribute of that type; the article on custom primitive types of the *Model types in applications* chapter shows one.

### Columns derived from the model

The annotation `<with-db-columns/>` requests a column for a property without a declaration in a `*Meta.xml` file:

```xml
<class name="Contract">
	<annotations>
		<table name="Contract"/>
		<with-db-columns/>
	</annotations>
	<attributes>
		<property name="title" type="tl.core:String">
			<annotations>
				<size-constraint upper-bound="200"/>
			</annotations>
		</property>
		<property name="shortName" type="tl.core:String">
			<annotations>
				<with-db-columns name="SHORT_NAME"/>
			</annotations>
		</property>
		<property name="remark" type="tl.core:Text">
			<annotations>
				<with-db-columns value="false"/>
			</annotations>
		</property>
	</attributes>
</class>
```

- **On a type**, it is the default for all properties stored with the objects of the type, including the inherited ones and those that subtypes add. A subtype with `<with-db-columns value="false"/>` switches it off for the properties it adds itself; inherited properties keep their column. A type whose generalizations have contradicting defaults must have the annotation itself, otherwise the start fails.
- **On a property**, it overrides the default of the type, in both directions. An overriding property without the annotation uses the decision for the overridden one.
- **`name`** is the name of the column in the database, used unchanged. Renaming the property then does not change the table. Without it, the column is named like a declared column with the name of the property (`shortName` becomes `SHORT_NAME`). An explicit `storage-attribute` of the storage takes precedence.

The columns are added to the table of each concrete type, unless the table or one of its super tables has the column already: a column declared for the attribute in a `*Meta.xml` file takes precedence. A subtype with its own `<table>` also gets the columns of the inherited properties. If the table itself is not declared, it is derived as well, as a versioned table with the super type `TLObject`. The table `GenericObject` never gets a column; annotate the type with `<table>` too.

| Property | Derived column |
|---|---|
| Single value | The database type, size and precision of the datatype, always nullable. |
| Text in a string column | The size is the upper bound of the `<size-constraint>` of the property, otherwise the size of the datatype (`tl.core:String`: 1333 characters). A form rejects a longer text. |
| Multiple values | A `CLOB` column, since all values are stored as one text. |
| Binary | None, the content stays in `FLEX_BINARY`. A binary column can be [declared](#binary-attributes). |
| Derived, abstract, or with a storage in tables of its own | None. |

Several properties of types in the same table with the same column name share the column, which gets the largest of the sizes. If their types differ, or if a name is already used by another column, the start fails with an error naming both; `name` resolves the conflict. An annotation at a property that cannot have a column is reported as warning.

The default of a type applies to properties only. A reference is stored in columns if it has the annotation itself, see [references in columns](#references-in-columns). Only the model files configured for the `ModelService` are considered.

The derived columns are part of the resolved configuration like declared ones: they are created with a new database and stored in the [stored schema](#the-stored-schema), and an existing database is [adapted at startup](#derived-columns-in-an-existing-database).

### References in columns

The annotation `<with-db-columns/>` at a reference stores it in columns instead of a link table:

```xml
<class name="Contract">
	<annotations>
		<table name="Contract"/>
	</annotations>
	<attributes>
		<reference name="customer" type="Customer">
			<annotations>
				<with-db-columns name="CUSTOMER"/>
			</annotations>
		</reference>
		<reference name="positions" type="Position" composite="true" multiple="true" ordered="true">
			<annotations>
				<with-db-columns/>
			</annotations>
		</reference>
	</attributes>
</class>
```

| Reference | Columns |
|---|---|
| Single, no composition | In the table of the object: the ID of the target, its type only if the targets can be in several tables, its revision only if the reference is historic. Deletion policy, history type and branch behavior are those of the link storage. |
| Composition, single or multiple | In the table of the parts: ID and type of the container, the composition reference, and the position if the reference is ordered. All compositions with parts in this table share these columns, since a part has one container. The table gets an index on the container, and the columns are part of its key attributes, so that the change log finds the container of a changed part. |
| Multiple without composition, backward reference | None, the annotation is an error. |

- **`name`** is the prefix of the columns in the database, used unchanged: `CUSTOMER` results in `CUSTOMER_ID`, `CUSTOMER_TYPE` and `CUSTOMER_REV`. A composition with a `name` gets columns of its own instead of the shared ones.
- The default of a type never applies to a reference. Without the annotation, or with `value="false"`, the reference uses a link table.
- An explicit `<storage-algorithm>` of the reference takes precedence.
- All part types of an annotated composition must be stored in one table other than `GenericObject`. If this table is versioned, the tables of the owners must be versioned, too, since an object with a history cannot refer to a container without one. The start fails otherwise, and also if column names collide or are too long; the message suggests a `name`.

The schema records the references of a table in the annotation `<inline-references>`. It decides about the storage, not the annotation in the model: that is why a reference keeps its columns when `<with-db-columns/>` is removed.

### Indexes for columns

The search for the objects with a certain value reads the whole table, unless the column has an index. The annotation `<with-db-index/>` at an attribute requests one:

```xml
<property name="number" type="tl.core:String">
	<annotations>
		<with-db-columns/>
		<with-db-index/>
		<size-constraint upper-bound="100"/>
	</annotations>
</property>
```

- The index is **not unique**. A unique index is declared in the `*Meta.xml` file.
- The attribute needs a column, either derived with `<with-db-columns/>` or declared in a `*Meta.xml` file. Without a column (stored in `FLEX_DATA`, in a link table, in the table `GenericObject`, or a computed value), the annotation has no effect, and the log contains a warning with the name of the attribute.
- No index is added, if the table has an index or primary key that starts with this column already (after `BRANCH`). The columns of a [reference](#references-in-columns) always have an index, therefore the annotation is not necessary there. It only matters for a declared reference with `use-default-index="false"`.
- Attributes that share a column share the index, one annotation is enough.
- An overriding attribute inherits the annotation, `value="false"` switches it off for the objects of its type. The annotation is not allowed on a type.

The index contains the column together with `BRANCH` and `REV_MAX`, in the [order of the table layout](doc:persistency/table-layout). This fits the search over the current objects: they are the rows with the largest `REV_MAX`. The index has the name `<table>_<column>`; a checksum replaces the end of a name that is too long, and is appended to a name that is already in use.

**Size of the values.** A column without limited size (multiple values, `tl.core:Text`) cannot be indexed. Most databases also limit the size of an index entry, and the longest possible value counts:

| Database | Bytes per index entry | Longest indexed text |
|---|---|---|
| H2 | no limit | no limit |
| Oracle | 6398 (block size 8 KB) | each `VARCHAR` column |
| MySQL | 3072 (page size 16 KB) | 764 characters |
| PostgreSQL | 2704 (page size 8 KB) | 666 characters |
| SQL Server | 1700 | 842 characters |
| Db2 | 1024 (page size 4 KB) | 248 characters |

A `tl.core:String` has 1333 characters without `<size-constraint>`. If a value may exceed the limit, the start fails before anything is changed. The error names the attribute and the largest possible upper bound. If a database uses another page size, the option `max-index-size` of the `sql-dialect` of the connection pool sets its limit.

An index that the current database allows may still be too large for another one, e.g. for the production database of an application that is developed with H2. The start logs one warning for each such index. It names the attribute, the databases with the required and the allowed size, and the upper bound of the `<size-constraint>` that fits in all of them. An application that will never use these databases switches the warning off by setting `max-index-size` explicitly. An index that is limited to 248 characters causes no warning.

### Derived columns in an existing database

Before the knowledge base starts, the `MigrationService` adapts the tables to the columns that the model requests (`ModelColumnAdaption`, registered in its `schema-adaptions`). This needs no migration, and also happens after the processors of a pending migration:

| Change in the model | Effect at the next start |
|---|---|
| Annotation added | The column is created, and the values move from `FLEX_DATA` to the column in all revisions and branches. Every revision reads the same values as before. |
| Annotation removed, or `value="false"` | The column and its values stay. The property keeps using the column, the stored schema keeps its definition. |
| Upper bound of the `<size-constraint>` raised | The column is enlarged. |
| Upper bound lowered | The column keeps its size, the start only logs an info entry. The form rejects a longer text. |
| `name` added, changed or removed | The column is renamed. If the target column exists already and the values are in `FLEX_DATA`, they move to it. |
| Data type changed so that the column needs another type | The start fails, a migration is required. |
| Property renamed | The upgrade of the model cannot detect this, see [renaming a property](doc:persistency/migrations#renaming-a-property). |
| `<with-db-index/>` added | The index is created. |
| `<with-db-index/>` removed, or `value="false"` | The index is dropped, since it contains no data of its own. An index [declared in a `*Meta.xml` file](#table-declarations-metaxml) is never dropped. |

The start fails with an error that names the properties, before anything is changed, if

- an existing value, also one of a former revision, is longer than the new column or has another type than the column (raise the size, or keep the property in `FLEX_DATA` with `<with-db-columns value="false"/>`),
- a column with `<with-db-index/>` is too large for an index, also because an existing column keeps its larger size (a migration with `<alter-column>` makes it smaller),
- a column to rename is also used by a property that keeps the name, has values of objects of other types, or if the table already has a column with the new name.

The type of the object decides about the column of a value: properties of the same name in different types of a table may have columns with different names.

The stored schema marks a derived column or index with `contributed="true"`. Only these are adapted automatically; a column [declared in a `*Meta.xml` file](#table-declarations-metaxml) is part of the application and still needs a migration.

The columns of a [reference](#references-in-columns) are adapted in the same way:

| Change in the model | Effect at the next start |
|---|---|
| Annotation added | The columns and the index are created, and the links move from the link table to the rows of the objects or of the parts in all revisions and branches. |
| Annotation removed, or `value="false"` | The reference keeps using its columns. |
| `name` added, changed or removed | The columns are renamed. |
| Type of the reference changed so that targets can be in several tables | The column with the type of the target is added. |
| Reference renamed | See [renaming a property](doc:persistency/migrations#renaming-a-property). |

The start fails before anything is changed, if

- a part has two containers at the same time, also in a former revision or in different compositions,
- an object has several links of a reference with a single value at the same time,
- a link refers to an object in a table that the model does not allow,
- the links of an ordered composition have no position,
- a changed definition needs other columns, and there are values: a composition becomes a plain reference or the other way round, a composition becomes ordered, the history type changes, or all targets are in another table,
- only some of the compositions that share their columns get a `name`.

An interrupted adaption is completed by the next start: the plan compares with the real tables, a value is deleted from `FLEX_DATA` or the link table in the transaction that writes it to the column, and the stored schema is written last. Only one node of a cluster adapts the tables, see [the migration lock](doc:persistency/migrations#lock-progress-and-resuming). The log contains the number of columns and values and the duration for each table. Without a change of the schema or of a model file, the start only compares them.

### Binary attributes

A `tl.core:Binary` attribute follows the same rule, but its values without a column of their own are rows of the table `FLEX_BINARY` instead of `FLEX_DATA`: the flex key columns (`BRANCH`, `TYPE`, `IDENTIFIER`, `ATTR`, the revision range) plus the columns of one `binary-hybrid` attribute. Content below the threshold (default 64 KB) is stored in the BLOB column of the row, larger content in a blob store (`BlobStoreService`), the row keeping its key and SHA-256 hash; size, content type and name are always stored in the row. The defaults are set on `FlexDataManagerFactory` (`binary-kind`, `binary-store`, `binary-threshold`); the annotation `<binary-storage kind="..." store="..." threshold="..."/>` of the model attribute overrides them.

A binary column of the object's table is declared with one of the binary attribute kinds; a plain `Blob` attribute is refused when the knowledge base starts:

- `<binary-inline>` stores the content in a BLOB column of the row,
- `<binary-ref store="...">` stores it in a blob store,
- `<binary-hybrid store="..." threshold="64KB">` decides per row by the size of the content.

Each kind also stores size, content type and name of the content. Inline content in a column suits small values only (a few KB, e.g. icons): in a versioned table, every change of any other attribute of the object writes a new row version, which carries a copy of the content, and the content is read with the row whenever the object is loaded. Large content, such as uploaded files, belongs in a blob store.

### Which properties have no column

When the model is loaded, `DynamicModelService` logs one entry of level INFO for each table other than `GenericObject` that stores objects of types with properties without a column. It names the table, the number of its columns and the properties, separated by `FLEX_DATA` and `FLEX_BINARY`:

```
Table 'PERSON' with 13 columns, properties without a column: 5. Stored in FLEX_DATA: tl.accounts:Person (firstName, lastName, mfaSecret, mfaRequirement, locked).
```

The table of the concrete type decides: an inherited property is listed for the table of each subtype that has no column for it. Derived and abstract properties are not listed, nor are properties with a storage in tables of its own. The entry describes a regular state, not a defect; it shows which properties are candidates for a column. `FlexStorageAnalysis.analyze(model, repository)` delivers the same information as objects.

The consequence: without `<with-db-columns/>`, a change in `*.model.xml` alone - a new class, a new attribute, a removed attribute - never changes the database schema. Its values go to the link tables or to `FLEX_DATA`. Giving an attribute a column of its own is a schema change plus a data move: [automatic](#derived-columns-in-an-existing-database) with the annotation, by a migration with a declared column.

## The stored schema

At the first start, when the sequence table does not exist yet, `InitialTableSetup` runs the configured setup actions: it creates all tables of the type system, imports the initial `data`, stores the resolved schema in the database and records the current migration versions. The automatic setup can be suppressed with the system property or environment variable `tl_noAutomaticalDatabaseSetup`.

The resolved schema is stored as XML in the table `TL_PROPERTIES` (`DBProperties`) under the key `KnowledgeBase.Default.schemaSetup` (`KBSchemaUtil`). The stored schema states the layout option `branch-last` explicitly, resolved against the database when it is stored; a stored schema without it describes the branch-first layout. A stored schema without `multiple-branches` describes tables with branch columns. On every later start `DBKnowledgeBase` reads its tables from this stored schema, not from the `*Meta.xml` files and the model. The `KnowledgeBaseConfiguration` property `override-persistent-type-definitions` makes it use the configuration files instead; it changes no table.

Before the knowledge base starts, `MigrationService` compares the configured schema with the stored one, type by type:

- A table that is configured but not stored is created automatically (`AddApplicationTypesProcessor`).
- A table that is stored but no longer configured is kept. Its declaration is written to `WEB-INF/autoconf/inapp-schema-<n>.meta.xml` together with an `inapp-schema-<n>.config.xml` that adds it to the type system `Default` again, so the declaration is not lost.
- A table that exists in both is not compared. A new or changed column, index, primary key or flag in its declaration is not applied to the database.
- The columns derived from the model are created, enlarged or renamed, see [derived columns in an existing database](#derived-columns-in-an-existing-database).
- If the type system options `multiple-branches` or `branch-last` (configured value, or the default of the database's SQL dialect) differ, the existing tables are converted to the configured layout before new tables are created (`AlignTableLayoutProcessor`, see [table layout](doc:persistency/table-layout#conversion-of-an-existing-database)).

After an explicit migration has run, the configured schema replaces the stored one (`StoreTypeConfiguration`). Derived columns that the model does not request any more, and the larger size of an existing derived column, are retained. An edited declaration without the matching migration processor therefore leaves the knowledge base believing in a column that the table does not have. Until then, a column added only to the declaration is unknown to the knowledge base, and the attribute's values go to `FLEX_DATA`.

### Comparison with the real tables

When the knowledge base starts, `KnowledgeBaseFactory` compares the tables of the database with the definitions the knowledge base uses (`KBSchemaUtil.checkTables()`). It logs one warning for each table with differences, naming all of them:

```
Database of knowledge base 'Default': Table 'OBJECT_LABEL' differs from its definition: Column 'LABEL' is missing. Unique index 'OBJECT_LABEL_LABEL_IDX' with the columns [LABEL, BRANCH, REV_MAX] is missing.
```

Reported are a missing table, a missing column, a column whose type or size cannot store all values of its definition, a column that is mandatory in the database only, a primary key with other columns, and a missing index. An index is found by its columns, their order and its uniqueness, not by its name. Additional tables, additional nullable columns and additional indexes are not reported. A larger type is not reported either, since a database may not have a type of its own for each declared type.

A table without a primary key gets the defined one, unless its rows violate it. Such duplicates are reported as warning. In the table `SECURITY_STORAGE` they are redundant: a complete rebuild of the security storage computes its rows anew, and the next start then creates the key.

Apart from that, the comparison changes nothing, and it never prevents the start. A reported difference is repaired by a migration (see [Changing the schema of an existing database](#changing-the-schema-of-an-existing-database)) or by a change in the database.

The model is handled separately: `DynamicModelService` compares the model of the `*.model.xml` files with the model stored in the database and applies the difference at startup. Its `auto-upgrade` setting (`UpgradeStrategy`) is `true` (upgrade, the default), `false` (ignore the change) or `prevent` (refuse to start until a migration describes the change); the upgrade changes the model only, not the tables and not the stored values.

## Changing the schema of an existing database

An explicit migration is a `*.migration.xml` file in `WEB-INF/kbase/migration/<module>/`, where `<module>` is the name registered in the `modules` of the `MigrationService`. Each file has a `version`, the `dependencies` on the latest versions of the modules it builds on, and processors that run in the phases `pre-processors`, `processors`, `migration` (a replay of the history) and `post-processors`. It runs once, at the first start of an application version that contains it. The archetype ships a launch configuration *Create migration template* that runs `CreateMigrationScriptTemplate --name <name>`, which creates the file with the current dependencies filled in.

The `dependencies` of a migration must contain every module the `dependencies` of its predecessor in the same module contain, otherwise the startup reports "Lost module dependency". A module that no longer depends on a module its earlier migrations listed (e.g. after a split of the module) names it in `dropped-dependencies` of its next migration, `CreateMigrationScriptTemplate` writes it there when the latest migration lists a module that is no longer upstream:

```xml
	<dropped-dependencies>
		<module name="tl-layout-formeditor"/>
	</dropped-dependencies>
```

As soon as one migration of a module names a module, every other migration of the module that does not name it gets an implicit dependency on its initial version `<initial>`. When an application adds a module with its own older migration history later (e.g. `tl-ai-core`), its earlier migrations would therefore depend on `<initial>` of that module. The first migration of the added module depends on an older version of `tl` than these application migrations, so the consistency check reports each of them ("... is to old since ..."). To prevent this, the first migration that names the added module lists it in `added-dependencies`; `CreateMigrationScriptTemplate` writes it there when an upstream module has migrations that the latest migration does not list. The earlier migrations stay unchanged:

```xml
	<added-dependencies>
		<module name="tl-ai-core"/>
	</added-dependencies>
```

The earlier migrations need no order relative to the migrations of the added module: a database that stores no version of the module skips them (see below). A database that already holds data of the module but has no stored version for it needs `minimum-modules`.

A migration runs only if the database stores a version of its module. The database setup stores the maximal version of every module with a migration folder, and every startup stores it for each module that has no stored version yet. A module without stored version is considered new to the application, e.g. a framework module just added as dependency, and its migrations are skipped (logged as "Skipping migrations of module ..."). This is wrong for an application whose database was created before it had its folder `WEB-INF/kbase/migration/<module>/`: its first migration must come with `minimum-modules="<module>"` in the configuration of the `MigrationService`, see [migration folder added to an existing application](doc:persistency/migrations#migration-folder-added-to-an-existing-application). Why a module with persistent types is a migration module from its first release on, and how persistent types move to another module or leave an application with their module, is described in [migrations and modules with persistent types](doc:persistency/migrations).

Processors are written with their tag name, or as `<processor class="…"/>` for a processor without one. The demo application added a column to its table `DemoTypes` like this (dependencies trimmed); the same `<mo_attribute>` was added to `DemoTypesMeta.xml`:

```xml
<migration config:interface="com.top_logic.knowledge.service.migration.MigrationConfig"
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
>
	<version name="Ticket_28074_add_demo_for_color_column"
		module="tl-demo"
	/>
	<dependencies>
		<dependency name="Ticket_27906_polymorphic_format_annotations"
			module="tl"
		/>
		...
	</dependencies>
	<processors>
		<add-mo-attribute table="DemoTypes">
			<mo_attribute att_name="color" att_type="String" mandatory="false" db_size="16">
				...
			</mo_attribute>
		</add-mo-attribute>
		...
	</processors>
</migration>
```

| Change | What it takes |
|---|---|
| New table in a `*Meta.xml` | Automatic. |
| New low-level table in `schemas` | Migration: `create-tables` with the `<schema>` entries. |
| Table removed from the declarations | Kept automatically and recovered into `WEB-INF/autoconf`. To drop it: migration with `<processor class="com.top_logic.knowledge.service.migration.processors.RemoveApplicationTypesProcessor">` listing it in `application-tables`, or `<delete-table>`; for the tables of a module removed from the application see [removing a module with persistent types](doc:persistency/migrations#removing-a-module-with-persistent-types). |
| Index requested by `<with-db-index/>`: annotation added or removed | Automatic, see [derived columns in an existing database](#derived-columns-in-an-existing-database). |
| Column requested by `<with-db-columns/>`: annotation added or removed, `name` or size constraint changed | Automatic, see [derived columns in an existing database](#derived-columns-in-an-existing-database). |
| Changed data type of a property with a derived column | Migration: [create the property again and convert its values](doc:persistency/migrations#changing-the-data-type-of-a-property), or `alter-column`, if the database can convert the values. |
| Renamed property | Migration: `update-property`, see [renaming a property](doc:persistency/migrations#renaming-a-property). |
| New declared column | Declaration plus migration: `add-mo-attribute` (a primitive column) or `add-mo-reference` (a reference column). |
| Changed size or type of a declared column | Declaration plus migration: `alter-column` (`table`, `column`, the new `db_size`, …). |
| Removed column | Declaration plus migration: `drop-column`. |
| Move a model attribute from `FLEX_DATA` into a declared column | Declare the column, then `add-mo-attribute` and `make-column-attribute` (`table`, `attribute`, `types`). |
| Move a model attribute from a column into `FLEX_DATA` | `make-flex-attribute` (`table`, `column`, `types`), then `drop-column`, and remove the column from the declaration. |
| Move objects of a model class to another table (changed `<table>`) | Migration: `move-objects` (`source-table`, `dest-table`, `types`). |
| New, changed or removed model class or attribute (`*.model.xml`) | Automatic model upgrade, unless `auto-upgrade` is `prevent`; model migration processors (`create-property`, `update-property`, `change-part-type`, …) describe it explicitly. |
| Branch support (`multiple-branches`), branch position (`branch-last`) | Automatic: the tables are converted at startup. Dropping the branch columns requires a database containing only the trunk. See [table layout](doc:persistency/table-layout#conversion-of-an-existing-database). |
| Versioning of a table (`versioned` of its `<metaobject>`) | Automatic: the changed definition is written to the stored schema at startup, see [changing the versioning of a table](doc:persistency/migrations#changing-the-versioning-of-a-table). |
| New, changed (`value-factory`) or removed computed attribute (`ComputedAttributeStorage`, no column) | Automatic: the changed definition is written to the stored schema at startup. |

At a start without migration, the `MigrationService` compares every type defined differently in the stored and in the configured schema (`AdoptTypeChangesProcessor`). It writes the configured definition to the stored schema, if the tables built from both definitions are equal: the same columns with type, size and nullability, the same primary key and the same indexes. The tables of all types are compared, so a change of an abstract type is adopted only if the tables of its concrete subtypes stay the same. A changed definition that changes a table (a new or changed column, `mandatory` of a column attribute, an index, …) is not adopted: the startup logs a warning per type naming the differing tables, columns and indexes and continues with the stored definition until a migration performs the change.
