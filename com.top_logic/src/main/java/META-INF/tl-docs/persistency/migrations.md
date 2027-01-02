---
description: Read before writing a data migration (*.migration.xml) of a module, making a module a migration module (<module> in the modules of MigrationService, WEB-INF/kbase/migration/<module>/), moving persistent types (tables, model classes) from one module to another or handing them over to an optional module, removing a module with persistent types from an application (<if-tables-undeclared> around <delete-class>, <delete-table>, <delete-module>), deleting the attribute values that an earlier migration left behind without their objects in FLEX_DATA and FLEX_BINARY (<delete-orphaned-attribute-values>), switching a table between versioned and unversioned, renaming a property or a reference or moving it to another type without losing its values (<update-property new-name>, <update-reference new-name>, the startup warning about a possible rename), deleting a property with its values (<delete-property>), changing the data type of a property with values (<convert-property-values>, PropertyValueConversion, ToBeDeleted_), replacing <historic-storage> by columns (<move-historic-reference-to-column>), deleting a reference or type whose values are stored in columns, making an attribute unique in an existing database (<merge-duplicate-objects> before the unique <mo_index> and <align-indexes>; <remove-duplicates> for duplicate links, <delete-objects>), or turning a reference from a part to its whole into a composition stored in a column of the part (<add-mo-reference>, <inline-composition-links part-reference>, <delete-parts-without-container>). Also explains the migration lock (migration.lock), the progress record (migration.progress), how an interrupted migration is resumed, and when the startup-actions of a migration run.
order: 15
---

# Migrations and modules with persistent types

The data of an application belongs to the modules that declare its tables (`*Meta.xml`) and model types (`*.model.xml`). A change to these declarations that is not applied automatically (see [changing the schema of an existing database](doc:persistency/type-systems#changing-the-schema-of-an-existing-database)) reaches an existing database only through a migration of a *migration module*. This article describes migration modules, when their migrations run, and what it takes to move persistent types to another module or to remove a module with persistent types from an application.

## Migration modules

A migration module is a module that has a name in the `modules` of the `MigrationService` configuration and a folder `WEB-INF/kbase/migration/<module>/` with its migrations:

```xml
<config service-class="com.top_logic.knowledge.service.migration.MigrationService">
	<instance>
		<modules>
			<module name="my-module" />
		</modules>
	</instance>
</config>
```

The migrations of a module form a chain of versions. Each `*.migration.xml` names its `version` (`name` and `module`) and in its `dependencies` the latest version of each module it builds on, its own predecessor in the same module included; a new migration is always the successor of the latest version of its module. `CreateMigrationScriptTemplate` creates a file with these dependencies filled in. The database stores the reached version of every migration module in `TL_PROPERTIES` (`databaseVersion.<module>`).

## When a migration runs

A migration runs once, at the first start of an application version that contains it, and only if the database stores a version of its module. A module without stored version counts as new to the application: it is assumed to have no data yet, its migrations are skipped (logged as "Skipping migrations of module ..."), and its latest version is stored (`MigrationUtil.getNewVersions`). The database setup of a new database stores the latest version of every migration module as well.

Two consequences follow:

- **A module with persistent types is a migration module from its first release on.** Its first migration may change nothing; it records the version of the module, so that every later migration of its data reaches the databases created with it. A module that becomes a migration module only when its first data migration is needed finds no stored version on the existing databases, and that migration is skipped there. Such a module ships its first data migration in another migration module whose version every affected database stores, usually a module it depends on, see [First data migration of a late migration module](#first-data-migration-of-a-late-migration-module).
- **A migration only reaches databases of applications that contain its module.** A migration that has to change the data of an application without a certain module must be part of a module that this application still contains.

### Migration folder added to an existing application

An application whose database was created before it had its folder `WEB-INF/kbase/migration/<module>/` has data, but no stored version of its module. It lists the module in `minimum-modules` of the `MigrationService`, so that its migrations are applied:

```xml
<config service-class="com.top_logic.knowledge.service.migration.MigrationService">
	<instance minimum-modules="tl, tl-element, my-app">
		<modules>
			<module name="my-app"/>
		</modules>
	</instance>
</config>
```

- The entry must come in the same release as the first migration. A start without it skips the migration and stores the latest version of the module; the migration then counts as applied, and adding the entry later has no effect.
- The value replaces the list inherited from the configurations of the modules the application depends on. It must therefore repeat the inherited entries (`tl, tl-element` in the example).

### First data migration of a late migration module

A module `my-feature` with the model module `my.feature`, which becomes a migration module only when its data must be changed, splits this change into two migrations:

- The first migration of `my-feature` has empty `<processors/>`. It only records the version of `my-feature`: an existing database stores it at the first start, and the later migrations of `my-feature` reach that database.
- The change itself is a migration of a migration module whose version every database with the data stores, for example `my-base`, a module `my-feature` depends on. It is the successor of the latest migration of `my-base`, created with `CreateMigrationScriptTemplate` in that module:

```xml
<migration config:interface="com.top_logic.knowledge.service.migration.MigrationConfig"
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
>
	<version name="Ticket_12345_remove_my_feature_data"
		module="my-base"
	/>
	<dependencies>
		...
	</dependencies>
	<processors>
		<delete-module name="my.feature"
			type-tables="GenericObject"
		/>
	</processors>
</migration>
```

The migration of `my-base` also runs on databases of applications without `my-feature`. Its processors must therefore leave a database without the data unchanged: `<delete-module>` logs a module that does not exist and deletes nothing.

## Lock, progress and resuming

A start whose database needs changes (pending migrations, automatic schema changes, missing versions) takes the *migration lock*, the global property `migration.lock` in `TL_PROPERTIES` holding the JVM name (`pid@host`) and start time of the node. Nodes of a cluster that start at the same time wait for it in `MigrationService.startUp()`, before they acquire the cluster startup token, and find the database migrated afterwards. A start without pending changes neither takes nor waits for the lock.

A migration is executed as a sequence of steps: the pre-processors and processors one by one, the check whether the tables can be adapted to the model, the rebuild of the revision cross reference together with the automatic schema adaption, the adaption of the tables to the [columns derived from the model](doc:persistency/type-systems#derived-columns-in-an-existing-database), the replay (if the migration has one), storing the new versions with the schema baseline, the post-processors of all migrations in one knowledge base transaction, and finally each startup action. Each step is committed together with the *progress* of the migration, the global property `migration.progress`, which names the migrations being applied and the number of completed steps. The last step deletes it.

A start that finds a progress resumes the interrupted migration after its last completed step. A step whose transaction was interrupted is repeated only on a database with transactional DDL; on any other database the start fails, and the database must be restored from a backup. The post-processors and the startup actions write no DDL and are always repeated if their transaction was not committed. The adaption to the derived columns compares with the real tables and can be repeated on every database. A lock left behind by a terminated run of the same node (same JVM name, other start time, e.g. after a container restart) is taken over. A lock of another node is waited for; after checking that this node no longer runs, the property `migration.lock` can be deleted manually, and the next start resumes the migration.

### When startup actions run

The `startup-actions` of a migration are its last steps. They run after all modules have been started and the startup transaction of the application has been committed, and before the `StartupHooks`, each in a knowledge base transaction of its own that also records its completion in the progress. An action therefore sees all objects created during the start, for example by an initial data import. If an action fails, the start fails; the preceding actions stay committed, and the next start executes only the pending actions. An action that was committed is never executed again.

The start that migrated holds the migration lock until its last startup action is committed. If the start fails after the migration, for example because a module does not start, the lock is released on shutdown and the progress is kept, so that the next start executes the pending startup actions.

## Removing a module with persistent types

When an application drops the dependency on a module with persistent types, its configuration no longer declares the module's tables and model types, but its database still holds them. Without a migration, the application boots, but keeps the data:

- `MigrationService` keeps each table that is stored but no longer declared and writes its declaration to `WEB-INF/autoconf/inapp-schema-<n>.meta.xml` together with an `inapp-schema-<n>.config.xml` that adds it to the type system again ("Recovering configurations for lost tables" in the log). The table and its rows stay in the database.
- `DynamicModelService` removes the model module that is no longer declared in its incremental model upgrade.

The engine does not remove the data of a module that an application no longer contains: deleting stored data is a decision of the application. The application removes it with a migration of its own, wrapped in `<if-tables-undeclared>`. This processor runs the processors in its `processors` only if the schema of the application declares none of the types in its `tables`; a type the stored schema does not know counts as undeclared. The migration thus deletes nothing as long as the module is part of the application, and stays harmless if the module is added again later:

```xml
<processors>
	<if-tables-undeclared>
		<tables>
			<table object_name="MyTable"/>
		</tables>
		<processors>
			<delete-class name="my.module:MyClass"
				type-table="MyTable"
			/>
			<delete-table>
				<table object_name="MyTable"/>
			</delete-table>
			<delete-module name="my.module"
				fail-on-existing-types="true"
			/>
		</processors>
	</if-tables-undeclared>
</processors>
```

Table, classes and model module are deleted in one migration, so that neither the recovery of the table nor the model upgrade reacts to the removed declarations:

- `<delete-class>` with `type-table` deletes the instances of the class in that table together with their generic attribute values (`FLEX_DATA` and, for binary values, `FLEX_BINARY`) and all links from or to them. It must run **before** the `<delete-table>` of the same table: it selects the instances through the table, and the generic attribute values and links are stored outside of it. Without `type-table`, they stay behind in the database. `<delete-class>` also deletes the values of the class's own references. Content that a deleted binary value kept in a blob store is removed by the next blob garbage collection, since no row references it any more.
- `<delete-table>` removes the type from the stored schema and drops its table. The revision cross reference (`RevisionXref`) of the dropped table is cleared at the end of the migration phase.
- `<delete-module>` with `fail-on-existing-types="true"` deletes the model module and fails if it still contains a type, i.e. a type the migration does not delete.

The processors delete only what exists, so the migration also runs on a database that lacks some of it: a missing class or model module is skipped, and `<delete-table>` leaves a type alone that the stored schema does not know. If the stored schema no longer knows the table, e.g. because an earlier migration dropped it, `<delete-class>` with `type-table` deletes the generic attribute values and links left behind by the objects of that table: all `FLEX_DATA` and `FLEX_BINARY` rows stored for the table and all links whose polymorphic end points to it.

Each class of the module gets its own `<delete-class>`; `<delete-module>` alternatively deletes the instances of all its classes through `type-tables`. The processors run in their order with the connection and log of the migration, as processors on the top level of a migration do.

### Values left behind by deleted objects

A migration that deletes the rows of objects without their generic attribute values, e.g. `<delete-table>` without a preceding `<delete-class>` with `type-table`, leaves rows in `FLEX_DATA` and `FLEX_BINARY` that no object refers to. They are not visible in the application, but the data stays in the database, and content of such a binary value in a blob store is never removed. `<delete-orphaned-attribute-values>` deletes these rows:

```xml
<processors>
	<delete-orphaned-attribute-values/>
</processors>
```

- A row is deleted, if the table of its object (column `TYPE`) contains no row with the same branch and identifier in any revision. The values of an object that was deleted in the application stay, as long as its history exists.
- If the table of the objects does not exist any more, all rows stored for it are deleted.
- The log contains the number of deleted values for each table.
- The next blob garbage collection removes the content of the deleted binary values from the blob store.

The step only runs, if a migration names it. In a migration that also deletes objects or tables, it comes last. The generic attribute tables are read completely, which takes time in a large database.

## Moving persistent types to another module

Moving a table declaration or a model module to another module changes no data: the database knows tables and model modules by name, not by the module that declares them. What changes is which module's migrations reach the data afterwards: the receiving module must be a migration module (see above), and later migrations of the moved types belong to it.

### Handing persistent types over to an optional module

If the receiving module is optional, i.e. not every application that contained the handing module contains it, the applications without it lose the declarations with the move. Their databases hold the data of the moved types as if the module had been removed (see [removing a module with persistent types](#removing-a-module-with-persistent-types)), and only the handing module can clean them up: its migrations are the only ones that reach these databases. The handing module therefore ships the `<if-tables-undeclared>` migration along with the move. In an application with the optional module, the schema declares the moved types, and their data is kept.

`tl-ai-core` handed the table `CookiePool` and the model module `tl.ai.cookiepool` over to the optional module `tl-ai-browser` in this way; the migration is `Ticket_30357_delete_cookie_pool_without_browser.migration.xml` in `WEB-INF/kbase/migration/tl-ai-core/` of `tl-ai-core`, and `tl-ai-browser` is a migration module.

## Changing the versioning of a table

Switching a table between versioned and unversioned (`versioned` of its `<metaobject>`) needs no migration: both kinds of table have the same columns. The knowledge base reads the flag from the stored schema. At the first start with the changed configuration, the `MigrationService` writes the changed definition of the type to the stored schema, so the table is handled with the new flag from this start on (see [changing the schema of an existing database](doc:persistency/type-systems#changing-the-schema-of-an-existing-database)).

A table that was versioned keeps the rows of its former states after the switch. The knowledge base removes them through the regular cleanup of unversioned types (`HistoryCleanup`, interval `cleanup-unversioned-types-interval` of the knowledge base configuration).

## Renaming a property

The values of a property are stored under its name, in a column or in `FLEX_DATA`. If only the model file changes, the automatic model upgrade removes the property and adds another one, whose values are empty. A migration declares the rename:

```xml
<processors>
	<update-property name="my.module:MyType#title" new-name="my.module:MyType#name"/>
</processors>
```

`<update-property>` changes the model and moves the values of all objects that have the property, including those of subtypes in other tables:

- A column [derived from the model](doc:persistency/type-systems#columns-derived-from-the-model) gets the name that belongs to the new name of the property. If properties of other types use the column, too, the values move to a new column instead.
- In `FLEX_DATA` and `FLEX_BINARY`, the values get the new name. The migration fails, if the objects already have values of this name.
- With an explicit column name (`<with-db-columns name="…"/>`) or an explicit `storage-attribute` in the storage of the property, the values stay where they are.
- A column declared in a `*Meta.xml` file is not renamed. Change the declaration and add `<alter-column>` with `new-name`, or bind the property to the column with `storage-attribute`.

The processors `<add-annotations>`, `<update-annotations>` and `<remove-annotations>` rename the derived column in the same way, if they change the `name` of `<with-db-columns>`.

The values of a reference are independent of its name, in a link table as well as in [columns](doc:persistency/type-systems#references-in-columns). `<update-reference>` with `new-name` keeps them, and `<update-class>` with `new-name` keeps those of all references of the type. Columns without an explicit name are renamed at the end of the migration. `<delete-reference>`, `<delete-class>` and `<delete-module>` clear the columns of the deleted references and of the references to deleted objects.

### Moving a property to another type

If `new-name` of `<update-property>` names another type, all objects that still have the property keep their values, under the new name if it changes. Objects that do not have the property anymore lose their values, as if the property had been [deleted](#deleting-a-property) for them; the migration log contains the number of these values. Moving a property to a generalization therefore keeps all values. Moving it to a specialization keeps only the values of the instances of this specialization.

### Warning about a possible rename

If the model upgrade removes a property and adds one with the same type to the same class, it logs a warning with the matching `<update-property>`. The warning can be ignored, if the properties have nothing to do with each other.

## Deleting a property

```xml
<processors>
	<delete-property name="my.module:MyType#title"/>
</processors>
```

`<delete-property>` removes the property from the model and deletes its values of all instances of the owner and its specializations in all revisions:

- The values are deleted from `FLEX_DATA` and `FLEX_BINARY`. A property of the same name in an unrelated type keeps its values, also if both types use the same table.
- A column [derived from the model](doc:persistency/type-systems#columns-derived-from-the-model) is dropped. If another property uses the column, too, only the values of the deleted property are cleared.
- A column declared in a `*Meta.xml` file stays with its values. Remove the declaration and drop the column with `<drop-column>`.
- Deleting an override keeps the values, since they belong to the overridden property.

The name of the deleted property is available for another one afterwards, e.g. for an `<update-property>` with this `new-name` in the same migration.

## Changing the data type of a property

If the old and the new data type have different database types, the property cannot be changed in place: it is created again with the new type. A migration keeps the values with these steps:

```xml
<processors>
	<update-property name="my.module:MyType#size" new-name="my.module:MyType#ToBeDeleted_size"/>
	<create-property name="my.module:MyType#size" type="tl.core:Integer"/>
	<convert-property-values
		source="my.module:MyType#ToBeDeleted_size"
		target="my.module:MyType#size"
	/>
	<delete-property name="my.module:MyType#ToBeDeleted_size"/>
</processors>
```

The model comparison proposes this migration, with a random name after `ToBeDeleted_`. `<convert-property-values>` must be executed before `<delete-property>`, which deletes the old values.

`<convert-property-values>` converts the values of all objects in all revisions, regardless of whether they are stored in `FLEX_DATA` or in a column. The elements of a property with multiple values are converted one by one. A property that overrides another one has no values of its own and cannot be converted. By default, the values are converted between text, number, date and boolean, if the result represents the same value:

| Value | Conversion |
| --- | --- |
| Number | As text with a decimal point and without thousands separator, e.g. `-3.5`. A number with a fraction is no integer. The precision of a floating point number may change. |
| Date | As text `2026-01-15T14:30:00.000Z`, a day as `2026-01-15`, a time as `14:30:00`. As number, the milliseconds since 1970-01-01 UTC. |
| Boolean | As text `true` or `false`, as number `1` or `0`. |
| Empty text | No value of the other data types. |

If a value cannot be converted, the migration fails. The error message in the log names the property, the number of these values and some examples. There is no option to ignore them, but the migration can specify its own rule, a Java class that implements `PropertyValueConversion`:

```java
public class SizeConversion implements PropertyValueConversion {
	@Override
	public Object convert(TLPrimitive sourceType, TLPrimitive targetType, Object value) {
		return switch ((String) value) {
			case "small" -> 1;
			case "large" -> 2;
			default -> null;
		};
	}
}
```

```xml
<convert-property-values
	source="my.module:MyType#ToBeDeleted_size"
	target="my.module:MyType#size"
>
	<conversion class="my.module.SizeConversion"/>
</convert-property-values>
```

The rule gets the application value and returns the one of the target property, or `null` for no value. An exception marks a value that cannot be converted. The rule cannot access the knowledge base, since the processors of a migration run before it is started. A `<migration-script>` is no alternative: it runs as startup action, when the old values are already deleted.

## Changing annotations without losing own settings

The model can be changed in the running application, too. A migration that replaces an annotation of a delivered attribute can keep such a change:

```xml
<processors>
	<remove-annotations name="my.module:MyType#owner">
		<annotation class="com.top_logic.element.config.annotation.TLOptions">
			<annotations>
				<options>
					<options-by-expression function="x -> all(`my.module:Owner`)"/>
				</options>
			</annotations>
		</annotation>
	</remove-annotations>
	<add-annotations name="my.module:MyType#number"
		only-if-absent="true"
	>
		<annotations>
			<label-position value="above-value"/>
		</annotations>
	</add-annotations>
</processors>
```

- `<remove-annotations>` removes an annotation with a value in `<annotations>` only if the stored annotation equals this value. Without a value, it always removes the annotation.
- `<add-annotations>` with `only-if-absent="true"` keeps an annotation of the same type that the attribute already has. By default, it replaces it.

The automatic upgrade of the model at the start of the application does not make this distinction: if an annotation differs between the delivered model and the one of the last start, it replaces the stored annotation in any case. After both processors the two models are equal, so that the automatic upgrade does not touch the attribute.

## Replacing `<historic-storage>`

`<historic-storage>` stores a reference to a certain version of an object in four rows of `FLEX_DATA` with the suffixes `_BRC`, `_REV`, `_ID` and `_TYPE`. It is deprecated: a reference with `history-type="historic"` and [`<with-db-columns/>`](doc:persistency/type-systems#references-in-columns) stores the same information in columns of the table.

```xml
<reference name="version"
	history-type="historic"
	type="Document"
>
	<annotations>
		<with-db-columns/>
	</annotations>
</reference>
```

The values are not moved automatically. If only the model file changes, the start stops with an error that names the reference and the processor `<move-historic-reference-to-column>`. This processor fills existing columns only, so the migration creates the columns first:

```xml
<processors>
	<add-mo-reference table="MyTable">
		<reference
			att_name="version"
			history-type="historic"
			monomorphic="true"
			target-type="Document"
		/>
	</add-mo-reference>
	<move-historic-reference-to-column
		reference="version"
		source-attribute="version"
		table="MyTable"
	/>
	<update-reference name="my.module:MyType#version"
		history-type="historic"
	/>
	<remove-annotations name="my.module:MyType#version">
		<annotation class="com.top_logic.element.config.annotation.TLStorage"/>
	</remove-annotations>
	<add-annotations name="my.module:MyType#version">
		<annotations>
			<with-db-columns/>
		</annotations>
	</add-annotations>
</processors>
```

- `att_name` is the name of the reference, or the `name` in `<with-db-columns>`.
- `target-type` is the table of the possible targets, with `monomorphic="true"`. If the targets can be in several tables, use `monomorphic="false"` and `target-type="Object"`.
- `<add-mo-reference>` creates the columns in the given table and all its subtables. `<move-historic-reference-to-column>` moves the values of the objects in a single table. Add one for each table with instances of the type.
- `<update-reference>` is required only if the reference did not have the `history-type` `historic` before.

At the end of the migration, the columns are those requested by the model. A complete example is the migration `Ticket_30982_historic_reference_columns.migration.xml` of `tl-demo`.

## Making an attribute unique

With a unique index (`<mo_index unique="true">` in its `<metaobject>`), a table declares that no two objects share the values of the indexed columns. The declaration alone does not reach an existing database (see [changing the schema of an existing database](doc:persistency/type-systems#changing-the-schema-of-an-existing-database)): the index is created by `<align-indexes>` in a migration, and the database refuses to create it while the table holds rows violating it. An application that makes an attribute unique afterwards therefore merges the existing duplicates first, in the same migration:

```xml
<processors>
	<merge-duplicate-objects
		table="MyTable"
		types="my.module:MyType"
		key-attributes="name"
	/>
	<align-indexes tables="MyTable"/>
</processors>
```

`<merge-duplicate-objects>` groups the living objects of each type in `types` that are stored in `table` by the current values of the `key-attributes`. Of the objects with the same key, the oldest remains (lowest creation revision, then lowest identifier). For each of the others:

- All references to it are redirected to the remaining object in all revisions, in the link tables of references as well as in foreign key columns of other tables. An owner that referenced the remaining object and the duplicate in the same reference references the remaining object once.
- Its values that the remaining object lacks are taken over: generic attribute values (`FLEX_DATA` and, for binary values, `FLEX_BINARY`), the rows of tables storing attribute values such as multilingual texts, and the links of its references. The remaining object keeps all values of its own. It has a value it takes over from the revision on in which the duplicate got it, at the earliest after the last revision in which it had a value of its own.
- It is deleted with all its revisions, its generic attribute values and its links.

Each merge is written to the migration log. A database without duplicates is not changed, and a type that the stored model does not contain is skipped with a warning.

The options decide what counts as a duplicate:

- `key-attributes` lists one or more attributes whose values together form the key, e.g. `key-attributes="name, version"`. Each attribute is read from the column of that name of the table or, if the table has no such column, from the generic attribute values. The values are compared as they are stored, in the column or in a typed data column of the generic attribute values; values of different types are different keys. An object that lacks the value of one of the attributes is not merged. An attribute stored as large text or as binary value is no key: the processor reports it as error with its table and type and merges no objects.
- `include-subtypes` (default `false`) decides about subtypes: without it, each type in `types` has its own keys and objects of its subtypes are not touched; with it, a type and all its subtypes share their keys.
- Objects of different branches are never merged.

An application with encrypted attribute values (`EncryptedFlexDataManagerFactory`) stores all generic attribute values of an object that are not binary together in one encrypted binary value, the attribute `_` in `FLEX_BINARY`. The processor decrypts it with the key of the application, reads key attributes from it and takes over each of its values by the rule above, history included. The log does not show an encrypted key value. The key must be available when the migration runs: the `MigrationService` must depend on the `EncryptionService`, as `top-logic.encrypted.config.xml` configures it. If the processor needs encrypted values it cannot decrypt, it reports an error naming the table, the objects and the reason and merges nothing.

The processor compares the values as they are stored. If the unique index is declared over a column, the attribute must already be stored in that column when `<align-indexes>` runs: an attribute that was a generic attribute so far is merged first (the processor reads it from the generic attribute values), then moved to its column (`<make-column-attribute>`), and the index is aligned last.

Two related processors do not replace it:

- `<remove-duplicates>` removes duplicate *links* of a link table, i.e. the same value assigned more than once to the same owner in a reference. It prepares a unique index of a link table and does not touch objects.
- `<delete-objects>` deletes the rows of the objects of a type and their generic attribute values (`FLEX_DATA` and `FLEX_BINARY`). The links from or to them stay behind, and no reference is redirected. It is no way to drop duplicates that are still referenced.

## Turning a reference to the whole into a composition

If the objects of a type refer to the object they belong to (`Part#whole`), nothing deletes them with it. As parts of a composition (`Whole#parts`) they are deleted on every way their whole is deleted. An existing database keeps the parts with their history, if the migration moves the links of the reference to the column of the composition. In the model, `Part#whole` becomes the inverse reference of the composition, so that code reading it stays unchanged:

```xml
<processors>
	<add-mo-reference table="MyPart">
		<reference
			att_name="whole"
			branch-global="false"
			deletion-policy="delete-referer"
			history-type="current"
			mandatory="true"
			monomorphic="false"
			target-type="MyWhole"
		/>
	</add-mo-reference>
	<create-reference name="my.module:Whole#parts"
		composite="true"
		multiple="true"
		navigate="true"
		type="my.module:Part"
	>
		<annotations>
			<storage-algorithm>
				<inline-set-storage container-column="whole"/>
			</storage-algorithm>
		</annotations>
	</create-reference>
	<inline-composition-links
		container="whole"
		part-reference="my.module:Part#whole"
		reference="my.module:Whole#parts"
		source-table="hasWrapperAttValue"
	/>
	<delete-parts-without-container
		container="whole"
		table="MyPart"
		type="my.module:Part"
	/>
	<delete-reference name="my.module:Part#whole"
		association-table="hasWrapperAttValue"
	/>
	<create-inverse-reference name="my.module:Part#whole"
		inverse-reference="my.module:Whole#parts"
	/>
</processors>
```

- `<add-mo-reference>` adds the column the `<metaobject>` of the part declares. With `mandatory="true"` and `monomorphic="false"` the database refuses to store a part without its whole.
- `<inline-composition-links>` writes the links to the column, in every revision the whole the part had in it. With `part-reference`, the links of this reference are taken, which point from the part to its whole; without it, the links of the composition itself. `source-table` is the table of the links: `hasWrapperAttValue`, or `hasWrapperDeleteReferer` for a reference with the deletion policy `delete-referer`.
- `<delete-parts-without-container>` deletes the living parts whose column is empty or refers to a deleted object, with their generic attribute values and links. If the parts have parts themselves, migrate the outer composition first.
- `<delete-reference>` skips a reference that is an inverse one already, so the migration can be repeated.
