/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.Log;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Settings;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaContributor;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.element.meta.kbbased.filtergen.AttributeValueLocatorFactory;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelConfigLoader;
import com.top_logic.model.TLModel;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.element.config.ModelConfig;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.config.annotation.WithDBIndex;
import com.top_logic.util.model.CompatibilityService;
import com.top_logic.util.model.ModelService;

/**
 * {@link SchemaContributor} that adds the columns and indexes requested by the {@link WithDBColumns}
 * and {@link WithDBIndex} annotations in the model files of the application.
 *
 * <p>
 * The model is only loaded if at least one of the model files configured for the
 * {@link DynamicModelService} contains one of the annotations. The derived columns and indexes are
 * computed once per instance.
 * </p>
 *
 * @see DBColumnDerivation
 */
public class ModelSchemaContributor implements SchemaContributor {

	/** The tags of the annotations that change the tables. */
	private static final Set<String> ANNOTATION_TAGS = Set.of(WithDBColumns.TAG_NAME, WithDBIndex.TAG_NAME);

	/** The names of the annotations that change the tables. */
	private static final Set<String> ANNOTATION_INTERFACES =
		Set.of(WithDBColumns.class.getName(), WithDBIndex.class.getName());

	/**
	 * The services required to load the model.
	 *
	 * <p>
	 * They are not active yet, when the tables of an empty database are created.
	 * </p>
	 */
	static final BasicRuntimeModule<?>[] MODEL_SERVICES =
		{ Settings.Module.INSTANCE, AttributeSettings.Module.INSTANCE, CompatibilityService.Module.INSTANCE,
			AttributeValueLocatorFactory.Module.INSTANCE };

	/** The derived definitions, <code>null</code> before they are successfully computed. */
	private List<MetaObjectConfig> _derived;

	/**
	 * Creates a {@link ModelSchemaContributor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ModelSchemaContributor(InstantiationContext context,
			PolymorphicConfiguration<? extends ModelSchemaContributor> config) {
		super();
	}

	@Override
	public void contribute(Log log, SchemaConfiguration schema) {
		List<MetaObjectConfig> derived = derived(log, schema);
		if (derived != null) {
			DBColumnDerivation.addTo(schema, derived);
		}
	}

	private synchronized List<MetaObjectConfig> derived(Log log, SchemaConfiguration schema) {
		if (_derived == null) {
			_derived = derive(log, schema);
		}
		return _derived;
	}

	/**
	 * Computes the derived definitions.
	 *
	 * @return <code>null</code>, if errors were reported.
	 */
	private static List<MetaObjectConfig> derive(Log log, SchemaConfiguration schema) {
		long start = System.nanoTime();
		DynamicModelService.Config<?> modelService = modelService(log);
		if (modelService == null || !isAnnotationUsed(modelService)) {
			logDuration("No database columns requested by the model", start);
			return List.of();
		}

		BufferingProtocol problems = new BufferingProtocol(new LogProtocol(ModelSchemaContributor.class));
		DBHelper dialect = dialect();
		List<MetaObjectConfig> result = ModuleUtil.INSTANCE.inModuleContext(
			() -> DBColumnDerivation.derive(problems, loadModel(modelService), schema, dialect, otherDialects(dialect)),
			MODEL_SERVICES);
		if (problems.hasErrors()) {
			log.error("Cannot derive the database columns requested by the model: "
				+ String.join(" ", problems.getErrors()));
			return null;
		}
		logDuration("Derived the database columns requested by the model", start);
		return result;
	}

	private static void logDuration(String message, long start) {
		Logger.info(message + " (" + (System.nanoTime() - start) / 1000000 + " ms).", ModelSchemaContributor.class);
	}

	/**
	 * The configuration of the model service, <code>null</code> if there is none.
	 */
	static DynamicModelService.Config<?> modelService(Log log) {
		try {
			return ApplicationConfig.getInstance()
				.getServiceConfiguration(ModelService.class) instanceof DynamicModelService.Config<?> config ? config
					: null;
		} catch (ConfigurationException ex) {
			log.error("Cannot access the configuration of the model service.", ex);
			return null;
		}
	}

	/**
	 * Loads the model from the model files of the given service.
	 */
	static TLModel loadModel(DynamicModelService.Config<?> modelService) {
		LogProtocol log = new LogProtocol(ModelSchemaContributor.class);
		ModelConfig modelConfig = new ModelConfigLoader().load(new DefaultInstantiationContext(log), modelService);
		TLModel result = DynamicModelService.loadTransientModel(log, modelConfig);
		log.checkErrors();
		return result;
	}

	private static DBHelper dialect() {
		if (!ConnectionPoolRegistry.Module.INSTANCE.isActive()) {
			return null;
		}
		try {
			return ConnectionPoolRegistry.getDefaultConnectionPool().getSQLDialect();
		} catch (SQLException ex) {
			throw new RuntimeException("Cannot access the default database.", ex);
		}
	}

	/**
	 * The databases to check the indexes for in addition to the given one.
	 *
	 * <p>
	 * With an explicit {@link DBHelper.Config#getMaxIndexSize() limit}, the application is
	 * adjusted to its database.
	 * </p>
	 */
	static List<DBHelper> otherDialects(DBHelper dialect) {
		return dialect == null || dialect.getConfig().getMaxIndexSize() != null ? List.of()
			: DBHelper.supportedDialects();
	}

	/**
	 * Whether a model file of the given service contains a {@link WithDBColumns} or
	 * {@link WithDBIndex} annotation.
	 *
	 * @implNote Scanning the files is much faster than parsing them to a {@link ModelConfig}.
	 */
	static boolean isAnnotationUsed(DynamicModelService.Config<?> modelService) {
		for (DynamicModelService.Config.DeclarationConfig declaration : modelService.getDeclarations()) {
			String file = declaration.getFile();
			BinaryContent content = FileManager.getInstance().getData(file);
			try (InputStream in = content.getStream()) {
				if (containsAnnotation(XMLStreamUtil.getDefaultInputFactory().createXMLStreamReader(in))) {
					return true;
				}
			} catch (IOException | XMLStreamException ex) {
				throw new RuntimeException("Cannot read model file '" + file + "'.", ex);
			}
		}
		return false;
	}

	private static boolean containsAnnotation(XMLStreamReader reader) throws XMLStreamException {
		while (reader.hasNext()) {
			if (reader.next() != XMLStreamReader.START_ELEMENT) {
				continue;
			}
			String interfaceName = reader.getAttributeValue(ConfigurationSchemaConstants.CONFIG_NS,
				ConfigurationSchemaConstants.CONFIG_INTERFACE_ATTR);
			if (ANNOTATION_TAGS.contains(reader.getLocalName())
				|| interfaceName != null && ANNOTATION_INTERFACES.contains(interfaceName)) {
				return true;
			}
		}
		return false;
	}

}
