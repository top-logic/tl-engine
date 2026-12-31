/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.db.sql.SQLStatement;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.SerializingTransformer;
import com.top_logic.knowledge.service.encryption.data.EncryptedValuesTable;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.knowledge.wrap.person.PersonalConfigurationWrapper;
import com.top_logic.model.migration.Util;

/**
 * {@link MigrationProcessor} merging the {@link PersonalConfigurationWrapper personal
 * configurations} of each {@link Person} into one.
 *
 * <p>
 * The configuration created last remains. It takes over the settings it lacks from the others, the
 * youngest of them first. The others are deleted with their values and their links to the person.
 * Each merge is logged, a database without duplicate configurations is not changed.
 * </p>
 *
 * <p>
 * Encrypted settings are read and written with the key of the application. If the settings of a
 * person with several configurations cannot be decrypted, this is reported as error and no
 * configurations are merged.
 * </p>
 *
 * <p>
 * The processor prepares the unique index of the table
 * {@link PersonalConfigurationWrapper#HAS_CONFIGURATION} created by {@link AlignIndexesProcessor}.
 * </p>
 */
public class MergePersonalConfigurationsProcessor
		extends AbstractConfiguredInstance<MergePersonalConfigurationsProcessor.Config>
		implements MigrationProcessor {

	/**
	 * Configuration options of {@link MergePersonalConfigurationsProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<MergePersonalConfigurationsProcessor> {

		/**
		 * Tag name of {@link Config} in a migration script.
		 */
		String TAG_NAME = "merge-personal-configurations";

	}

	/**
	 * Creates a {@link MergePersonalConfigurationsProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MergePersonalConfigurationsProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		MORepository types = context.getPersistentRepository();
		if (!(types.getTypeOrNull(PersonalConfigurationWrapper.HAS_CONFIGURATION) instanceof MOClass links)
			|| !(types.getTypeOrNull(PersonalConfigurationWrapper.OBJECT_NAME) instanceof MOClass configurations)) {
			log.info("No tables for personal configurations, nothing to merge.");
			return;
		}
		try {
			new Merge(context, log, connection, types, links, configurations).run();
		} catch (SQLException | IOException | IllegalStateException ex) {
			log.error("Failed to merge personal configurations: " + ex.getMessage(), ex);
		}
	}

	/**
	 * A person in a branch.
	 */
	private record PersonKey(long branch, long id) {
		// Pure value.
	}

	/**
	 * A link from a person to a personal configuration.
	 *
	 * @param id
	 *        The identifier of the link.
	 * @param configuration
	 *        The identifier of the {@link PersonalConfiguration}.
	 * @param revCreate
	 *        The revision in which the configuration was created. A value before all revisions, if the
	 *        configuration does not exist.
	 */
	private record Link(long id, long configuration, long revCreate) {
		// Pure value.
	}

	/**
	 * The merge of the configurations of one person.
	 *
	 * @param remaining
	 *        The link to the remaining configuration.
	 * @param obsolete
	 *        The other links, the one to the youngest configuration first.
	 * @param encryptedValues
	 *        The encrypted settings by the identifier of their configuration.
	 */
	private record Plan(PersonKey person, Link remaining, List<Link> obsolete,
			Map<Long, Map<String, Object>> encryptedValues) {
		// Pure value.
	}

	private static final class Merge {

		private static final long NOT_CREATED = -1;

		/** Alias of the table of the links. */
		private static final String LINKS = "l";

		/** Alias of the table of the configurations. */
		private static final String CONFIGURATIONS = "c";

		private final MigrationContext _context;

		private final Log _log;

		private final PooledConnection _connection;

		private final MOClass _links;

		private final MOClass _configurations;

		private final String _branchColumn;

		private final List<String> _flexTables;

		private final EncryptedValuesTable _encrypted;

		Merge(MigrationContext context, Log log, PooledConnection connection, MORepository types, MOClass links,
				MOClass configurations) throws SQLException {
			_context = context;
			_log = log;
			_connection = connection;
			_links = links;
			_configurations = configurations;
			_branchColumn = context.getSQLUtils().branchColumnOrNull();
			_flexTables = Util.getFlexTables(connection);
			_encrypted = new EncryptedValuesTable(connection, types, _branchColumn);
		}

		void run() throws SQLException, IOException {
			// Read all encrypted values before the first change.
			List<Plan> plans = new ArrayList<>();
			for (Map.Entry<PersonKey, List<Link>> entry : linksByPerson().entrySet()) {
				List<Link> links = entry.getValue();
				if (links.size() > 1) {
					links.sort(Comparator.comparingLong(Link::revCreate).thenComparingLong(Link::configuration)
						.thenComparingLong(Link::id).reversed());
					plans.add(new Plan(entry.getKey(), links.get(0), links.subList(1, links.size()),
						encryptedValues(entry.getKey(), links)));
				}
			}
			for (Plan plan : plans) {
				merge(plan);
			}
			if (!plans.isEmpty()) {
				_context.invalidateXRef(_links);
				_context.invalidateXRef(_configurations);
			}
			_log.info("Merged the personal configurations of " + plans.size() + " persons.");
		}

		private Map<PersonKey, List<Link>> linksByPerson() throws SQLException {
			String configurationColumn = referenceColumn(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
			SQLExpression sameObject = and(
				eqSQL(column(CONFIGURATIONS, BasicTypes.IDENTIFIER_DB_NAME), column(LINKS, configurationColumn)),
				eqSQL(column(CONFIGURATIONS, BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV)));
			if (_branchColumn != null) {
				sameObject =
					and(sameObject, eqSQL(column(CONFIGURATIONS, _branchColumn), column(LINKS, _branchColumn)));
			}
			SQLStatement select = select(
				columns(
					columnDef(column(LINKS, referenceColumn(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME)), "person"),
					columnDef(column(LINKS, BasicTypes.IDENTIFIER_DB_NAME), "link"),
					columnDef(column(LINKS, configurationColumn), "configuration"),
					columnDef(column(CONFIGURATIONS, BasicTypes.REV_CREATE_DB_NAME), "created"),
					_context.getSQLUtils().branchColumnDef(LINKS)),
				leftJoin(
					table(_links.getDBMapping().getDBName(), LINKS),
					table(_configurations.getDBMapping().getDBName(), CONFIGURATIONS),
					sameObject),
				eqSQL(column(LINKS, BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV)));

			Map<PersonKey, List<Link>> result = new LinkedHashMap<>();
			try (ResultSet rows = query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
				while (rows.next()) {
					long revCreate = rows.getLong(4);
					if (rows.wasNull()) {
						revCreate = NOT_CREATED;
					}
					result.computeIfAbsent(new PersonKey(rows.getLong(5), rows.getLong(1)), x -> new ArrayList<>())
						.add(new Link(rows.getLong(2), rows.getLong(3), revCreate));
				}
			}
			return result;
		}

		private String referenceColumn(String reference) {
			return ((MOReference) _links.getAttributeOrNull(reference)).getColumn(ReferencePart.name).getDBName();
		}

		private void merge(Plan plan) throws SQLException {
			PersonKey person = plan.person();
			long remaining = plan.remaining().configuration();
			Map<String, Object> encrypted = plan.encryptedValues().get(remaining);
			Map<String, Object> encryptedResult = encrypted == null ? new LinkedHashMap<>() : new LinkedHashMap<>(encrypted);
			Set<String> settings = new HashSet<>(encryptedResult.keySet());
			settings.addAll(plainSettings(person, remaining));
			boolean encryptedChanged = false;

			Set<Long> merged = new HashSet<>();
			merged.add(remaining);
			for (Link link : plan.obsolete()) {
				long obsolete = link.configuration();
				delete(_links, person, link.id());
				if (!merged.add(obsolete)) {
					// Several links to the same configuration.
					continue;
				}

				Set<String> takenOver = new TreeSet<>();
				for (String setting : plainSettings(person, obsolete)) {
					if (!settings.contains(setting)) {
						moveSetting(person, obsolete, remaining, setting);
						takenOver.add(setting);
					}
				}
				Map<String, Object> obsoleteEncrypted = plan.encryptedValues().getOrDefault(obsolete, Map.of());
				for (Map.Entry<String, Object> entry : obsoleteEncrypted.entrySet()) {
					// A plain value of the same configuration has been taken over before.
					if (!settings.contains(entry.getKey()) && takenOver.add(entry.getKey())) {
						encryptedResult.put(entry.getKey(), entry.getValue());
						encryptedChanged = true;
					}
				}
				settings.addAll(takenOver);

				for (String flexTable : _flexTables) {
					execute(SQLFactory.delete(table(flexTable), values(person, obsolete)));
				}
				delete(_configurations, person, obsolete);
				_log.info("Merged personal configuration " + obsolete + " of person " + person.id()
					+ " into configuration " + remaining + ", settings taken over: " + takenOver + ".");
			}

			if (encryptedChanged) {
				if (encrypted != null) {
					execute(SQLFactory.delete(
						table(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME),
						setting(person, remaining, SerializingTransformer.ENCODED_ATTRIBUTE)));
				}
				_encrypted.insert(_configurations.getName(), person.branch(), remaining,
					plan.remaining().revCreate(), Revision.CURRENT_REV, encryptedResult);
			}
		}

		/**
		 * The names of the settings of the given configuration that are stored without encryption.
		 */
		private Set<String> plainSettings(PersonKey person, long configuration) throws SQLException {
			Set<String> result = new TreeSet<>();
			for (String flexTable : _flexTables) {
				SQLStatement select = selectDistinct(
					columns(columnDef(AbstractFlexDataManager.ATTRIBUTE_DBNAME)),
					table(flexTable), values(person, configuration));
				try (ResultSet rows = query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
					while (rows.next()) {
						String setting = rows.getString(1);
						if (!SerializingTransformer.ENCODED_ATTRIBUTE.equals(setting)) {
							result.add(setting);
						}
					}
				}
			}
			return result;
		}

		private Map<Long, Map<String, Object>> encryptedValues(PersonKey person, List<Link> links)
				throws SQLException, IOException {
			Map<Long, Map<String, Object>> result = new LinkedHashMap<>();
			if (!_flexTables.contains(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
				return result;
			}
			List<SQLColumnDefinition> columns = new ArrayList<>();
			for (String column : _encrypted.getContentColumns()) {
				columns.add(columnDef(column));
			}
			for (Link link : links) {
				SQLStatement select = select(columns, table(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME),
					setting(person, link.configuration(), SerializingTransformer.ENCODED_ATTRIBUTE));
				try (ResultSet rows = query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
					if (rows.next()) {
						try {
							result.put(link.configuration(), _encrypted.read(rows, 1));
						} catch (IOException | IllegalStateException ex) {
							throw new IOException("The encrypted settings of personal configuration "
								+ link.configuration() + " of person " + person.id() + " cannot be read: "
								+ ex.getMessage() + " No configurations merged.", ex);
						}
					}
				}
			}
			return result;
		}

		private void moveSetting(PersonKey person, long source, long target, String setting) throws SQLException {
			for (String flexTable : _flexTables) {
				execute(update(table(flexTable), setting(person, source, setting),
					columnNames(AbstractFlexDataManager.IDENTIFIER_DBNAME), expressions(literalLong(target))));
			}
		}

		private void delete(MOClass type, PersonKey person, long id) throws SQLException {
			execute(SQLFactory.delete(table(type.getDBMapping().getDBName()),
				inBranch(person, eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), literalLong(id)))));
		}

		private void execute(SQLStatement statement) throws SQLException {
			query(statement).toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		}

		/** Condition selecting the values of the given configuration in a table of dynamic values. */
		private SQLExpression values(PersonKey person, long configuration) {
			return inBranch(person, and(
				eqSQL(column(AbstractFlexDataManager.TYPE_DBNAME),
					literal(DBType.STRING, _configurations.getName())),
				eqSQL(column(AbstractFlexDataManager.IDENTIFIER_DBNAME), literalLong(configuration))));
		}

		/** Condition selecting the value of a single setting in a table of dynamic values. */
		private SQLExpression setting(PersonKey person, long configuration, String setting) {
			return and(values(person, configuration),
				eqSQL(column(AbstractFlexDataManager.ATTRIBUTE_DBNAME), literal(DBType.STRING, setting)));
		}

		private SQLExpression inBranch(PersonKey person, SQLExpression condition) {
			return _branchColumn == null ? condition
				: and(condition, eqSQL(column(_branchColumn), literalLong(person.branch())));
		}

	}

}
