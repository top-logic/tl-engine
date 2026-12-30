/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.io.IOError;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Log;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.TLID;
import com.top_logic.basic.col.MapUtil;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.element.config.DefinitionReader;
import com.top_logic.element.config.ExtendsConfig;
import com.top_logic.element.config.ModelConfig;
import com.top_logic.element.config.ModuleConfig;
import com.top_logic.element.config.ObjectTypeConfig;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.meta.kbbased.WrapperMetaAttributeUtil;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.model.diff.apply.ApplyModelPatch;
import com.top_logic.element.model.diff.compare.CreateModelPatch;
import com.top_logic.element.model.diff.config.DiffElement;
import com.top_logic.element.model.migration.model.UpdateTLPropertyProcessor;
import com.top_logic.element.structured.wrap.StructuredElementWrapperFactory;
import com.top_logic.element.util.model.ElementModelService;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.wrap.ValueProvider;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.config.TLModuleAnnotation;
import com.top_logic.model.config.TypeConfig;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TLOverlayModel;
import com.top_logic.model.impl.generated.TLObjectBase;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.CompatibilityService;
import com.top_logic.util.model.ModelService;

/**
 * Service managing the dynamic application model.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@ServiceDependencies({
	CompatibilityService.Module.class,
	WrapperMetaAttributeUtil.Module.class,
})
public class DynamicModelService extends ElementModelService implements TLFactory {

	/**
	 * Sequence of {@link MigrationProcessor} that can be execute to apply a model patch within a
	 * migration.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface MigrationProcessors extends ConfigurationItem {

		/**
		 * {@link MigrationProcessor}s to execute.
		 */
		@DefaultContainer
		List<PolymorphicConfiguration<? extends MigrationProcessor>> getProcessors();

	}

	/**
	 * Property in {@link DBProperties} that stores the factory defaults of the application model.
	 * 
	 * <p>
	 * When new application versions are shipped, this version is used as base-line for applying
	 * model patches to the current application model that may have changed due to in-app
	 * development.
	 * </p>
	 */
	public static final String APPLICATION_MODEL_PROPERTY = "applicationModel";

	/**
	 * Configuration options for {@link DynamicModelService}.
	 */
	public interface Config<I extends DynamicModelService> extends ElementModelService.Config<I> {

		/** Property name for {@link #getDeclarations()} */
		String DECLARATIONS = "declarations";

		/** Property name for {@link #getSettings()} */
		String SETTINGS = "settings";

		/**
		 * Strategy to follow, if the static model configuration of the current software version
		 * differs from the persistent model baseline.
		 */
		@Name("auto-upgrade")
		UpgradeStrategy getAutoUpgrade();

		/**
		 * List of model file references that together build up the the application model.
		 */
		@Name(DECLARATIONS)
		@Key(DeclarationConfig.FILE)
		List<DeclarationConfig> getDeclarations();

		/**
		 * All configured modules of the dynamic application model.
		 */
		@Name(SETTINGS)
		@Key(ModuleConfig.NAME)
		@EntryTag(ModuleConfig.TAG_NAME)
		Map<String, ModuleSetting> getSettings();

		/**
		 * Reference to a model file.
		 */
		interface DeclarationConfig extends ConfigurationItem {

			/** Property name of {@link #getFile()}. */
			String FILE = "file";

			/**
			 * Configuration file with the model types.
			 */
			@Name(FILE)
			@Mandatory
			String getFile();

			/** @see #getFile() */
			void setFile(String config);

		}

		/**
		 * Configuration options for a module of the dynamic application model.
		 * 
		 * <p>
		 * Overlay configuration to {@link ModuleConfig}.
		 * </p>
		 * 
		 * <p>
		 * Note: Ideally, {@link ModuleSetting} would be exactly {@link ModuleConfig} and should
		 * automatically be interpreted as overlay configuration to the unified configuration read
		 * from all model declaration files. Unfortunately, this is not possible by using the type
		 * {@link ModelConfig} as (super interface of) {@link ModuleSetting}, because inheriting of
		 * (mandatory) attributes from the base configuration does not work: The base configuration
		 * is not known at the time, the settings are read. This would require to duplicate all
		 * mandatory attribute values in the settings overlay (e.g. the singleton types, even if
		 * only the role assignments should be specified in the settings).
		 * </p>
		 */
		public interface ModuleSetting extends AnnotatedConfig<TLModuleAnnotation> {

			/** Property name of {@link #isEnabled()}. */
			String ENABLED = "enabled";

			/**
			 * The structure name
			 */
			@Name(ModuleConfig.NAME)
			@Mandatory
			public String getName();

			/**
			 * Whether the module is active in the current application setup.
			 */
			@BooleanDefault(true)
			@Name(ENABLED)
			boolean isEnabled();

			@Override
			@DefaultContainer
			Collection<TLModuleAnnotation> getAnnotations();
		}
	}

	private final ConcurrentMap<String, ModelFactory> _factories = new ConcurrentHashMap<>();

	private ModelConfig _modelConfig;

	/**
	 * Creates a {@link DynamicModelService} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DynamicModelService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The (configuration of the) application model.
	 */
	public ModelConfig getModelConfig() {
		return _modelConfig;
	}

	@Override
	public TLFactory getFactory() {
		return this;
	}

	/**
	 * The factory for types in the module of the given name.
	 */
	public ModelFactory getFactory(String moduleName) {
		TLModule module = getModel().getModule(moduleName);
		if (module == null) {
			throw new IllegalArgumentException("No such module: " + moduleName);
		}
		return getFactory(module);
	}

	/**
	 * The factory for types in the given module.
	 */
	public ModelFactory getFactory(TLModule module) {
		String moduleName = module.getName();
		ModelFactory result = _factories.get(moduleName);
		if (result != null) {
			if (result.getModule() != module && module.tValid() && !result.getModule().tValid()) {
				// This may happen when deleting and re-creating modules with the same name in an
				// in-app develompemnt/test cycle.
				_factories.remove(moduleName);
			} else {
				return result;
			}
		}

		try {
			return registerFactory(ApplicationConfig.getInstance().getServiceStartupContext(), module);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	@Override
	public TLObject createObject(TLClass type, TLObject context, ValueProvider initialValues, TLID id) {
		return getFactory(type.getModule()).createObject(type, context, initialValues, id);
	}

	@Override
	public Group createGroup() {
		return (Group) createObject(Group.getGroupType());
	}

	@Override
	public Group createRepresentativeGroup() {
		return (Group) createObject(Group.getRepresentativeGroupType());
	}

	/**
	 * All active factories.
	 */
	public Collection<ModelFactory> getFactories() {
		return Collections.unmodifiableCollection(_factories.values());
	}

	/**
	 * @implNote The whole setup runs without an access check: the security configuration is resolved
	 *           against the very model that is built here, so it cannot exist yet (it is started as an
	 *           extension point of this service, i.e. immediately afterwards). Setting up the model
	 *           touches the model itself - allocating the module singletons applies the default values
	 *           of their attributes, and a {@code default-by-expression} default that allocates objects
	 *           executes <i>TL-Script</i>. See {@link ModelAccessRights#getInstance()}.
	 */
	@Override
	protected void startUpInContext() throws ConfigurationException, KnowledgeBaseException {
		ThreadContext.<Void, ConfigurationException, KnowledgeBaseException> withoutSecurityChecks(() -> {
			internalStartUpInContext();
			return null;
		});
	}

	private void internalStartUpInContext() throws ConfigurationException, KnowledgeBaseException {
		super.startUpInContext();

		InstantiationContext context = ApplicationConfig.getInstance().getServiceStartupContext();
		
		Transaction tx = kb().beginTransaction(I18NConstants.MODEL_SERVIVE_STARTUP);
		try {
			_modelConfig = new ModelConfigLoader().load(context, config());
			if (_modelConfig == null) {
				// Boot without configuration, read existing configuration from DB.
				_modelConfig = parseConfig(loadStoredConfig(startupConnection()));
			} else {
				new ConstraintChecker().check(context, _modelConfig);
				setupModel();
			}

			startModules(context);
			logSystemColumnProperties(log(), getModel());
			logAttributesWithoutInheritance(log(), getModel());
			logFlexProperties(log(), getModel(), kb().getMORepository());
			context.checkErrors();

			tx.commit();
		} catch (KnowledgeBaseException ex) {
			throw new KnowledgeBaseRuntimeException(ex);
		} catch (SQLException ex) {
			throw new KnowledgeBaseRuntimeException(ex);
		} finally {
			tx.rollback();
		}
	}

	/**
	 * Adjusts the current application model to changes in the application configuration.
	 */
	private void setupModel() throws SQLException {
		PooledConnection connection = startupConnection();
		String oldConfigXML = loadStoredConfig(connection);
		if (oldConfigXML == null) {
			initModel(connection);
		} else {
			upgradeModel(connection, oldConfigXML);
		}
	}

	private PooledConnection startupConnection() {
		return KBUtils.getCurrentContext(kb()).getConnection();
	}

	private String loadStoredConfig(PooledConnection connection) throws SQLException {
		return DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, APPLICATION_MODEL_PROPERTY);
	}

	private void initModel(PooledConnection connection) throws SQLException {
		// No old model, initial setup or legacy upgrade.

		TLModel dbModel = getModel();
		boolean initialSetup = dbModel.getModules().isEmpty();

		Protocol log = log();

		if (!initialSetup) {
			// The model baseline was lost, the current configuration is used as new baseline, but
			// there may be missing migrations due to the missing baseline. Compare the current
			// model in the database with a model setup from the configuration. Any difference may
			// be an indication for a missing migration.

			TLModel baselineModel = loadTransientModel(log, _modelConfig);
			log.checkErrors();

			CreateModelPatch patchCreator = new CreateModelPatch();
			patchCreator.addPatch(dbModel, baselineModel);

			List<DiffElement> patch = patchCreator.getPatch();
			if (!patch.isEmpty()) {
				Logger.info("Restoring missing model baseline.", DynamicModelService.class);

				try {
					MigrationProcessors processors = TypedConfiguration.newConfigItem(MigrationProcessors.class);
					ApplyModelPatch.applyPatch(new BufferingProtocol(), ModelCopy.copy(getModel()), null, patch,
						processors.getProcessors());
					new ConstraintChecker().check(log(), processors);

					Logger.info(
						"The following migration would adjust the existing model to the current configuration:\n"
							+ processors,
						DynamicModelService.class);
				} catch (RuntimeException ex) {
					Logger.error(
						"Failed to create migration making persistent model match configuration: \n" + patch, ex,
						DynamicModelService.class);
				}
			}
		}

		// Note: This must be done after producing the automatic migration instructions above.
		// Otherwise, new types, and modules would no appear in the diff.
		ModelResolver modelResolver = new ModelResolver(log, dbModel, getFactory());
		modelResolver.createModel(_modelConfig);
		modelResolver.complete();

		storeModelConfig(connection);
	}

	private void upgradeModel(PooledConnection connection, String oldConfigXML) throws SQLException {
		UpgradeStrategy autoUpgrade = config().getAutoUpgrade();
		if (autoUpgrade == UpgradeStrategy.IGNORE) {
			// No incremental update.
			Logger.info("Automatic model upgrade disabled.", DynamicModelService.class);
			return;
		}

		Protocol log = log();

		TLModel oldModel;
		try {
			oldModel = loadTransientModel(log, oldConfigXML);
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("Cannot parse old model configuration, no schema upgrade possible.", ex);
		}

		TLModel newModel = loadTransientModel(log, _modelConfig);
		log.checkErrors();

		CreateModelPatch patchCreator = new CreateModelPatch();
		patchCreator.addPatch(oldModel, newModel);

		List<DiffElement> patch = patchCreator.getPatch();
		if (!patch.isEmpty()) {
			logPossibleRenames(log, oldModel, newModel);
			if (autoUpgrade == UpgradeStrategy.PREVENT) {
				MigrationProcessors processors;
				try {
					processors = TypedConfiguration.newConfigItem(MigrationProcessors.class);
					ApplyModelPatch.applyPatch(log, ModelCopy.copy(getModel()), getFactory(), patch,
						processors.getProcessors());
				} catch (RuntimeException ex) {
					Logger.error("Failed to apply model patch: " + ex.getMessage() + "\n" + patch, ex,
						DynamicModelService.class);
					throw ex;
				}

				throw new IllegalStateException(
					"Model baseline differs from static model, auto-upgrade diabled, migration required: "
						+ processors);
			}

			Logger.info("Started incremental model upgrade.", DynamicModelService.class);

			MigrationProcessors processors;
			try {
				processors = TypedConfiguration.newConfigItem(MigrationProcessors.class);
				ApplyModelPatch.applyPatch(log, getModel(), getFactory(), patch, processors.getProcessors());
				new ConstraintChecker().check(log(), processors);
			} catch (RuntimeException ex) {
				Logger.error("Failed to apply model patch: " + ex.getMessage() + "\n" + patch, ex,
					DynamicModelService.class);
				throw ex;
			}

			storeModelConfig(connection);

			Logger.info("Ended incremental model upgrade.", DynamicModelService.class);

			Logger.info(
				"Note: The following processors can be used in automatic data migration to avoid the incremental model upgrade: "
						+ processors,
				DynamicModelService.class);

		} else {
			Logger.info("Model baseline matches static model, no upgrade required.", DynamicModelService.class);
		}
	}

	/**
	 * Reports a warning for each property of the new model that may be a renamed property of the old
	 * one.
	 *
	 * <p>
	 * The upgrade cannot distinguish a new name from the replacement of a property: The values of the
	 * removed property are not found under the new name. The warning contains the migration that
	 * preserves them.
	 * </p>
	 */
	static void logPossibleRenames(Protocol log, TLModel oldModel, TLModel newModel) {
		for (TLModule newModule : newModel.getModules()) {
			TLModule oldModule = oldModel.getModule(newModule.getName());
			if (oldModule == null) {
				continue;
			}
			for (TLClass newType : newModule.getClasses()) {
				if (!(oldModule.getType(newType.getName()) instanceof TLClass oldType)) {
					continue;
				}
				for (TLStructuredTypePart removed : propertiesMissingIn(oldType, newType)) {
					for (TLStructuredTypePart added : propertiesMissingIn(newType, oldType)) {
						if (isPossibleRename(removed, added)) {
							logPossibleRename(log, removed, added);
						}
					}
				}
			}
		}
	}

	private static List<TLStructuredTypePart> propertiesMissingIn(TLClass type, TLClass other) {
		return type.getLocalParts().stream()
			.filter(part -> part.getModelKind() == ModelKind.PROPERTY && other.getPart(part.getName()) == null)
			.collect(Collectors.toList());
	}

	private static boolean isPossibleRename(TLStructuredTypePart removed, TLStructuredTypePart added) {
		String column = DBColumnRequests.getColumnName(removed);
		return TLModelUtil.qualifiedName(removed.getType()).equals(TLModelUtil.qualifiedName(added.getType()))
			&& removed.isMultiple() == added.isMultiple()
			// With the same column, the values are found under the new name.
			&& (column == null || !column.equals(DBColumnRequests.getColumnName(added)));
	}

	private static void logPossibleRename(Protocol log, TLStructuredTypePart removed, TLStructuredTypePart added) {
		UpdateTLPropertyProcessor.Config rename =
			TypedConfiguration.newConfigItem(UpdateTLPropertyProcessor.Config.class);
		rename.setName(partName(removed));
		rename.setNewName(partName(added));
		MigrationProcessors processors = TypedConfiguration.newConfigItem(MigrationProcessors.class);
		processors.getProcessors().add(rename);
		log.info("The property '" + TLModelUtil.qualifiedName(removed) + "' is removed, and '"
			+ TLModelUtil.qualifiedName(added) + "' of the same type is added. If this is a new name of the property,"
			+ " its values are only preserved with the following migration: " + processors, Log.WARN);
	}

	private static QualifiedPartName partName(TLStructuredTypePart part) {
		QualifiedPartName result = TypedConfiguration.newConfigItem(QualifiedPartName.class);
		result.setName(TLModelUtil.qualifiedName(part));
		return result;
	}

	/**
	 * Parses the given XML as {@link ModelConfig} and instantiates a transient {@link TLModel}.
	 */
	public static TLModel loadTransientModel(Protocol log, String modelXML) throws ConfigurationException {
		ModelConfig modelConfig = parseConfig(modelXML);
		TLModel oldModel = loadTransientModel(log, modelConfig);
		log.checkErrors();
		return oldModel;
	}

	private static ModelConfig parseConfig(String oldConfigXML) throws ConfigurationException {
		/* Note: Unlike the configuration which is read from the file system, the constraints are
		 * not checked on the content from the database. This would only cause problems if a new
		 * constraint was added */
		return (ModelConfig) TypedConfiguration.parse(CharacterContents.newContent(oldConfigXML));
	}

	private void storeModelConfig(PooledConnection connection) throws SQLException {
		// Note: One must not pretty print the stored configuration, since this would change
		// multi-line text properties (such as search expression source code). In consequence, the
		// stored model would not match the current configuration and the model would be migrated
		// during each boot.
		String currentConfigXML = TypedConfiguration.toStringRaw(_modelConfig);
		DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, APPLICATION_MODEL_PROPERTY, currentConfigXML);
	}

	/**
	 * Instantiates the given {@link ModelConfig} into a transient {@link TLModel}.
	 */
	public static TLModel loadTransientModel(Protocol log, ModelConfig modelConfig) {
		return loadModel(log, new TLModelImpl(), null, modelConfig);
	}

	/**
	 * Instantiates the given {@link ModuleConfig} as transient module over the given base model.
	 *
	 * <p>
	 * The module lies in a {@link TLOverlayModel} over the base model: its types may refer to the
	 * types of the base model, but the module is not entered into the base model. In contrast to
	 * the modules of the application model, a class without generalization does not extend
	 * <code>tl.model:TLObject</code>, since a transient class cannot extend a persistent one.
	 * </p>
	 *
	 * @param log
	 *        The {@link Protocol} to report errors to.
	 * @param base
	 *        The model whose types the module may use.
	 * @param moduleConfig
	 *        The definition of the module.
	 * @return The new transient module.
	 */
	public static TLModule loadTransientModule(Protocol log, TLModel base, ModuleConfig moduleConfig) {
		ModelResolver resolver = new ModelResolver(log, new TLOverlayModel(base), null) {
			@Override
			protected void autoExtendTLObject(ModuleConfig moduleConf) {
				// A transient class cannot extend the persistent class tl.model:TLObject.
			}
		};
		TLModule result = resolver.createModule(moduleConfig);
		resolver.complete();
		return result;
	}

	/**
	 * Instantiates the given {@link ModelConfig} in the given {@link TLModel}.
	 */
	private static TLModel loadModel(Protocol log, TLModel model, TLFactory factory, ModelConfig modelConfig) {
		ModelResolver resolver = new ModelResolver(log, model, factory);
		resolver.createModel(modelConfig);
		resolver.complete();

		return model;
	}

	@Override
	protected void initEnums() throws ConfigurationException, IOError, KnowledgeBaseException {
		// Deactivated, even legacy enums are now directly created within their module.
	}

	private Config<?> config() {
		return (Config<?>) getConfig();
	}

	private void startModules(InstantiationContext context) {
		for (TLModule module : getModel().getModules()) {
			startModule(context, module);
		}
	}

	private void startModule(InstantiationContext context, TLModule module) {
		context.info("Starting module '" + module + "'.");
		getFactory(module);
	}

	/**
	 * Reports an error for each property of the given model that stores its values in a system
	 * column, see {@link PrimitiveStorage#systemColumnError(TLStructuredTypePart)}.
	 *
	 * <p>
	 * The model editors and the model upgrade refuse such a property. A model that has one from an
	 * earlier version still loads: a value of such a property fails only when it is stored, and the
	 * engine does not rename the property itself.
	 * </p>
	 */
	static void logSystemColumnProperties(Protocol log, TLModel model) {
		for (TLStructuredTypePart part : PrimitiveStorage.systemColumnProperties(model)) {
			log.error("Attribute '" + TLModelUtil.qualifiedName(part)
				+ "' stores its values in the system column '" + part.getName()
				+ "'. Rename the attribute with a model migration and move its values with a data migration,"
				+ " or bind the column on purpose with <primitive-storage storage-attribute=\"" + part.getName()
				+ "\"/> (an add-annotations migration).");
		}
	}

	/**
	 * Reports a warning for each attribute of the given model with a fallback that never applies to a
	 * stored object, because its storage attribute cannot be empty, see
	 * {@link StorageWithFallback#canInherit(TLStructuredType)}.
	 *
	 * <p>
	 * An attribute that overrides a reported attribute is not reported again. If a type overrides the
	 * storage attribute only, the inherited attribute is reported with the storage attribute of that
	 * type.
	 * </p>
	 */
	static void logAttributesWithoutInheritance(Protocol log, TLModel model) {
		for (TLModule module : model.getModules()) {
			for (TLType type : module.getTypes()) {
				if (!(type instanceof TLStructuredType structuredType)) {
					continue;
				}
				for (TLStructuredTypePart part : structuredType.getAllParts()) {
					TLStructuredTypePart storage =
						AttributeWithFallbackStorage.getStorageNeverEmpty(structuredType, part);
					if (storage == null
						|| (part.getOwner() != structuredType && storage.getOwner() != structuredType)) {
						continue;
					}
					TLStructuredTypePart definition = part.getDefinition();
					if (definition.getOwner() != structuredType && AttributeWithFallbackStorage
						.getStorageNeverEmpty(definition.getOwner(), definition) != null) {
						continue;
					}
					log.info("The fallback of attribute '" + TLModelUtil.qualifiedName(part)
						+ "' does not apply to stored objects: its storage attribute '"
						+ TLModelUtil.qualifiedName(storage) + "' of type '"
						+ TLModelUtil.qualifiedName(storage.getType()) + "' cannot be empty."
						+ " Use a storage attribute that can be empty, for a boolean attribute one of type '"
						+ TypeSpec.TRISTATE_TYPE + "'.", Log.WARN);
				}
			}
		}
	}

	/**
	 * Reports for each table with objects of the given model the properties whose values are not
	 * stored in a column of the table, see {@link FlexStorageAnalysis}.
	 *
	 * <p>
	 * This is a regular state: a property needs no column. The values of a property with a column are
	 * faster to load and to search.
	 * </p>
	 */
	static void logFlexProperties(Protocol log, TLModel model, MORepository repository) {
		for (FlexStorageAnalysis.TableUsage usage : FlexStorageAnalysis.analyze(model, repository)) {
			if (usage.hasFlexProperties()) {
				log.info(usage.describe());
			}
		}
	}

	/**
	 * @see ApplicationObjectUtil#iTableName(TLType)
	 * 
	 * @see #iTableTypeName(String)
	 */
	public static String iTableName(TLType tableType) {
		return ApplicationObjectUtil.iTableName(tableType);
	}

	/**
	 * @see ApplicationObjectUtil#iTableTypeName(String)
	 * 
	 * @see #iTableName(TLType)
	 */
	public static String iTableTypeName(String tableName) {
		return ApplicationObjectUtil.iTableTypeName(tableName);
	}

	private ModelFactory registerFactory(final InstantiationContext context, TLModule module)
			throws ConfigurationException {
		String moduleName = module.getName();

		ModelFactory newFactory = createFactory(context, moduleName);
		newFactory.startUp(module);

		return MapUtil.putIfAbsent(_factories, moduleName, newFactory);
	}

	private ModelFactory createFactory(InstantiationContext context, String moduleName) throws ConfigurationException {
		String factoryClassName = TLModelNamingConvention.factoryClassName(getModel().getModule(moduleName));
		Class<?> implClass;
		if (factoryClassName == null) {
			implClass = StructuredElementWrapperFactory.class;
		} else {
			try {
				implClass = Class.forName(factoryClassName);
				if (!ModelFactory.class.isAssignableFrom(implClass)) {
					context.info(
						"Factory '" + factoryClassName + "' is no '" + ModelFactory.class.getName()
							+ "', using default.",
						Log.WARN);
					implClass = StructuredElementWrapperFactory.class;
				}
			} catch (ClassNotFoundException ex) {
				context.info(
					"No custom factory '" + factoryClassName + "' found for module '" + moduleName
						+ "', using default.");
				implClass = StructuredElementWrapperFactory.class;
			}
		}

		return (ModelFactory) ConfigUtil.newInstance(implClass);
	}

	@Override
	protected void shutDown() {
		shutDownFactories();
		_modelConfig = null;

		super.shutDown();
	}

	private void shutDownFactories() {
		for (ModelFactory factory : _factories.values()) {
			factory.shutDown();
		}
		_factories.clear();
	}

	/**
	 * Adds a model fragment to the existing model.
	 * 
	 * @param modelFragment
	 *        The model to be merged with the existing model.
	 */
	public void installFragment(ModelConfig modelFragment) {
		for (ModuleConfig moduleConf : modelFragment.getModules()) {
			shutdownModule(moduleConf.getName());
		}

		Protocol log = log();
		ModelResolver modelResolver = new ModelResolver(log, getModel(), getFactory());
		modelResolver.createModel(modelFragment);
		modelResolver.complete();
			
		InstantiationContext context = ApplicationConfig.getInstance().getServiceStartupContext();
		for (ModuleConfig moduleConf : modelFragment.getModules()) {
			startModule(context, modelResolver.getModel().getModule(moduleConf.getName()));
		}
	}

	private void shutdownModule(String moduleName) {
		ModelFactory factory = _factories.remove(moduleName);
		if (factory != null) {
			factory.shutDown();
		}
	}

	private static Protocol log() {
		return new BufferingProtocol(new LogProtocol(DynamicModelService.class));
	}

	/**
	 * @see #getFactory(String)
	 */
	public static ModelFactory getFactoryFor(String moduleName) {
		return getInstance().getFactory(moduleName);
	}

	/**
	 * @see #getFactories()
	 */
	public static Iterable<ModelFactory> getAllFactories() {
		return getInstance().getFactories();
	}

	/**
	 * Access to the {@link DynamicModelService} singleton.
	 */
	public static DynamicModelService getInstance() {
		return (DynamicModelService) ModelService.getInstance();
	}

	/**
	 * Ensures that all object types in the given module have at least
	 * {@link TLObjectBase#TL_OBJECT_TYPE} as super type.
	 * 
	 * @param moduleConfig
	 *        Module to adapt.
	 */
	public static void addTLObjectExtension(ModuleConfig moduleConfig) {
		if (moduleConfig.getName().equals(TlModelFactory.TL_MODEL_STRUCTURE)) {
			return;
		}
		for (TypeConfig type : moduleConfig.getTypes()) {
			if (!(type instanceof ObjectTypeConfig)) {
				continue;
			}
			addTLObjectExtension((ObjectTypeConfig) type);
		}
	}

	private static List<ExtendsConfig> addTLObjectExtension(ObjectTypeConfig objectType) {
		List<ExtendsConfig> generalizations = objectType.getGeneralizations();
		if (generalizations.isEmpty()) {
			generalizations.add(newTLObjectExtension());
		}
		return generalizations;
	}

	private static ExtendsConfig newTLObjectExtension() {
		ExtendsConfig extension = TypedConfiguration.newConfigItem(ExtendsConfig.class);
		extension.setQualifiedTypeName(
			TLModelUtil.qualifiedName(TlModelFactory.TL_MODEL_STRUCTURE, TLObject.TL_OBJECT_TYPE));
		return extension;
	}

	/**
	 * Loads the given XML content and extends the given model with the loaded {@link ModelConfig}.
	 *
	 * @param log
	 *        The {@link Log} to report progress to.
	 * @param model
	 *        The {@link TLModel} to extend.
	 * @param factory
	 *        The {@link TLFactory} to create instances in the given model.
	 * @param modelXml
	 *        The serialized {@link ModelConfig} to load and apply.
	 *
	 * @see DynamicModelService#extendModel(Protocol, TLModel, TLFactory, ModelConfig)
	 */
	public static void extendModel(Protocol log, TLModel model, TLFactory factory, BinaryContent modelXml) {
		extendModel(log, model, factory, DefinitionReader.readElementConfig(modelXml));
	}

	/**
	 * Extends the given model with the given {@link ModelConfig}.
	 * 
	 * @param log
	 *        The {@link Log} to report progress to.
	 * @param tlModel
	 *        The {@link TLModel} to extend.
	 * @param factory
	 *        The {@link TLFactory} to create instances in the given model.
	 * @param modelConfig
	 *        {@link ModelConfig} to instantiate in within the given {@link TLModel}.
	 */
	public static void extendModel(Protocol log, TLModel tlModel, TLFactory factory, ModelConfig modelConfig) {
		ModelResolver modelResolver = new ModelResolver(log, tlModel, factory);
		extendModel(log, tlModel, modelResolver, modelConfig);
		modelResolver.complete();
	}

	/**
	 * Extends the given model with the given {@link ModelConfig}.
	 *
	 * @param log
	 *        The {@link Log} to report progress to.
	 * @param model
	 *        The {@link TLModel} to extend.
	 * @param modelResolver
	 *        The algorithm for model element instantiation.
	 * @param modelConfig
	 *        {@link ModelConfig} to instantiate in within the given {@link TLModel}.
	 */
	public static void extendModel(Log log, TLModel model,
			ModelResolver modelResolver, ModelConfig modelConfig) {
		modelResolver.createModel(modelConfig);
	}

}
