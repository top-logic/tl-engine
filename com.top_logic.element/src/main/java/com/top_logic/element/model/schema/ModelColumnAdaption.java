/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.Log;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.UpgradeStrategy;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.SchemaAdaption;
import com.top_logic.model.TLModel;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.util.model.CompatibilityService;

/**
 * {@link SchemaAdaption} creating the columns that the {@link ModelSchemaContributor} derives from
 * the {@link WithDBColumns} annotations of the model.
 *
 * <p>
 * The values of the properties are moved from the table of dynamic attributes to their columns
 * including the history. A column is widened, if the size constraint of a property is raised, and
 * renamed, if the column name in the annotation changes. A column is never dropped.
 * </p>
 *
 * <p>
 * Without a difference between the stored and the configured schema, the model is only examined, if
 * a model file has changed since the last adaption: the change of a column name may assign a property
 * to a column that exists already.
 * </p>
 *
 * @see ColumnAdaptionPlan
 */
public class ModelColumnAdaption implements SchemaAdaption {

	/**
	 * Name of the {@link DBProperties} entry with the fingerprint of the model files that the tables
	 * are adapted to.
	 */
	public static final String MODEL_FINGERPRINT_PROPERTY = "modelColumns.modelFingerprint";

	private static final String DIGEST_ALGORITHM = "SHA-256";

	/**
	 * Creates a {@link ModelColumnAdaption} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ModelColumnAdaption(InstantiationContext context,
			PolymorphicConfiguration<? extends ModelColumnAdaption> config) {
		super();
	}

	@Override
	public boolean isPending(MigrationContext context, Log log, PooledConnection connection) throws SQLException {
		SchemaConfiguration stored = context.getPersistentSchema();
		DynamicModelService.Config<?> modelService = ModelSchemaContributor.modelService(log);
		if (stored == null || modelService == null) {
			return false;
		}
		SchemaConfiguration target = ContributedAttributes.target(stored, context.getApplicationSchema());
		if (ContributedAttributes.adopt(stored, target) != stored) {
			return true;
		}
		String storedFingerprint =
			DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, MODEL_FINGERPRINT_PROPERTY);
		if (storedFingerprint == null && !ContributedAttributes.hasContributed(stored)
			&& !ModelSchemaContributor.isAnnotationUsed(modelService)) {
			return false;
		}
		return !fingerprint(modelService, connection).equals(storedFingerprint);
	}

	@Override
	public void check(MigrationContext context, Log log, PooledConnection connection) throws SQLException {
		if (isPending(context, log, connection)) {
			withPlan(context, log, connection, ColumnAdaptionPlan::check);
		}
	}

	@Override
	public void apply(MigrationContext context, Log log, PooledConnection connection) throws SQLException {
		if (!isPending(context, log, connection)) {
			return;
		}
		withPlan(context, log, connection, ColumnAdaptionPlan::apply);
		if (!log.hasErrors()) {
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, MODEL_FINGERPRINT_PROPERTY,
				fingerprint(ModelSchemaContributor.modelService(log), connection));
		}
	}

	/**
	 * Operation on a {@link ColumnAdaptionPlan}.
	 */
	private interface PlanOperation {
		void perform(ColumnAdaptionPlan plan) throws SQLException;
	}

	private static void withPlan(MigrationContext context, Log log, PooledConnection connection,
			PlanOperation operation) throws SQLException {
		DynamicModelService.Config<?> modelService = ModelSchemaContributor.modelService(log);
		String baseline = baseline(connection);
		SQLException[] failure = { null };
		ModuleUtil.INSTANCE.inModuleContext(() -> {
			try {
				TLModel baselineModel = baseline == null ? null : parse(baseline);
				TLModel model = baselineModel != null && keepsBaseline(modelService) ? baselineModel
					: ModelSchemaContributor.loadModel(modelService);
				ColumnAdaptionPlan plan =
					new ColumnAdaptionPlan(context, log, connection, baselineModel == null ? model : baselineModel,
						model);
				if (!log.hasErrors()) {
					operation.perform(plan);
				}
			} catch (SQLException ex) {
				failure[0] = ex;
			}
			return null;
		}, AttributeSettings.Module.INSTANCE, CompatibilityService.Module.INSTANCE);
		if (failure[0] != null) {
			throw failure[0];
		}
	}

	private static String baseline(PooledConnection connection) throws SQLException {
		return DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY,
			DynamicModelService.APPLICATION_MODEL_PROPERTY);
	}

	private static TLModel parse(String baseline) {
		try {
			return DynamicModelService.loadTransientModel(new LogProtocol(ModelColumnAdaption.class), baseline);
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("Cannot parse the stored model.", ex);
		}
	}

	/**
	 * Whether the application continues to use the stored model, if it differs from the model files.
	 */
	private static boolean keepsBaseline(DynamicModelService.Config<?> modelService) {
		UpgradeStrategy strategy = modelService.getAutoUpgrade();
		return strategy == UpgradeStrategy.IGNORE || strategy == UpgradeStrategy.PREVENT;
	}

	/**
	 * Digest of everything that decides about the assignment of properties to columns.
	 */
	private static String fingerprint(DynamicModelService.Config<?> modelService, PooledConnection connection)
			throws SQLException {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance(DIGEST_ALGORITHM);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
		update(digest, String.valueOf(modelService.getAutoUpgrade()));
		for (DynamicModelService.Config.DeclarationConfig declaration : modelService.getDeclarations()) {
			String file = declaration.getFile();
			update(digest, file);
			try (InputStream in = FileManager.getInstance().getData(file).getStream()) {
				digest.update(in.readAllBytes());
			} catch (IOException ex) {
				throw new RuntimeException("Cannot read model file '" + file + "'.", ex);
			}
		}
		if (keepsBaseline(modelService)) {
			String baseline = baseline(connection);
			if (baseline != null) {
				update(digest, baseline);
			}
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	private static void update(MessageDigest digest, String text) {
		digest.update(text.getBytes(StandardCharsets.UTF_8));
	}

}
