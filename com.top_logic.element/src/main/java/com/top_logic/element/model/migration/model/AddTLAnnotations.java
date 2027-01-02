/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * {@link MigrationProcessor} for adding annotations to a model element. Already existing
 * annotations are replaced, unless {@link Config#isOnlyIfAbsent()} is set.
 * 
 * @see RemoveTLAnnotations
 * @see UpdateTLAnnotations
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AddTLAnnotations extends TLModelBaseLineMigrationProcessor<AddTLAnnotations.Config> {

	/**
	 * Configuration options of {@link AddTLAnnotations}.
	 */
	@TagName("add-annotations")
	public interface Config extends TLModelBaseLineMigrationProcessor.Config<AddTLAnnotations>,
			AnnotatedConfig<TLAnnotation> {

		/** Configuration name of {@link #isOnlyIfAbsent()}. */
		String ONLY_IF_ABSENT = "only-if-absent";

		/**
		 * Qualified name of the {@link TLModelPart} to add annotations to.
		 */
		@Mandatory
		String getName();

		/**
		 * Setter for {@link #getName()}.
		 */
		void setName(String value);

		/**
		 * Whether to add only those annotations that the model element does not have.
		 *
		 * <p>
		 * An annotation of the same type the model element already has is kept, e.g. because it was
		 * defined in the running application. By default, it is replaced.
		 * </p>
		 */
		@Name(ONLY_IF_ABSENT)
		boolean isOnlyIfAbsent();

	}

	private Util _util;

	/**
	 * Creates a {@link AddTLAnnotations} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AddTLAnnotations(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public boolean migrateTLModel(MigrationContext context, Log log, PooledConnection connection, Document tlModel) {
		try {
			_util = context.getSQLUtils();
			return internalDoMigration(context, log, connection, tlModel);
		} catch (Exception ex) {
			log.error("Adding part annotations failed at " + getConfig().location(), ex);
			return false;
		}
	}

	private boolean replace() {
		return !getConfig().isOnlyIfAbsent();
	}

	private boolean internalDoMigration(MigrationContext context, Log log, PooledConnection connection,
			Document tlModel) throws Exception {
		String name = getConfig().getName();
		int moduleTypeSepIdx = name.indexOf(TLModelUtil.QUALIFIED_NAME_SEPARATOR);
		if (moduleTypeSepIdx < 0) {
			_util.addModuleAnnotations(log, connection, name, getConfig(), replace());
			if (tlModel != null) {
				try {
					MigrationUtils.addModuleAnnotations(log, tlModel, name, getConfig(), replace());
				} catch (MigrationException ex) {
					log.error("Unable to add annotations to module '" + name + "'.", ex);
					return false;
				}
			}
			log.info("Added annotations to module '" + name + "'.");
			return true;
		}
		String moduleName = name.substring(0, moduleTypeSepIdx);
		Module module = _util.getTLModule(connection, TLContext.TRUNK_ID, moduleName);
		if (module == null) {
			log.info("No module with name '" + moduleName + "' found.", Log.WARN);
		}
		int typePartSepIdx = name.indexOf(TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR, moduleTypeSepIdx + 1);
		if (typePartSepIdx < 0) {
			String typeName = name.substring(moduleTypeSepIdx + 1);
			if (module != null) {
				_util.addTypeAnnotations(log, connection, module, typeName, getConfig(), replace());
			}
			if (tlModel != null) {
				try {
					addTypeAnnotations(log, tlModel, moduleName, typeName);
				} catch (MigrationException ex) {
					log.error(
						"Unable to add annotations to type '" + TLModelUtil.qualifiedName(moduleName, typeName) + "'.",
						ex);
					return false;
				}
			}
			log.info("Added annotation to type '" + TLModelUtil.qualifiedName(moduleName, typeName) + "'.");
			return true;
		}

		return PropertyStorageMigration.perform(context, log, connection, name,
			() -> migratePart(log, connection, tlModel, module, name, moduleTypeSepIdx, typePartSepIdx));
	}

	private boolean migratePart(Log log, PooledConnection connection, Document tlModel, Module module, String name,
			int moduleTypeSepIdx, int typePartSepIdx) throws Exception {
		String moduleName = name.substring(0, moduleTypeSepIdx);
		String typeName = name.substring(moduleTypeSepIdx + 1, typePartSepIdx);
		String partName = name.substring(typePartSepIdx + 1);
		if (module != null) {
			Type type = _util.getTLTypeOrNull(connection, module, typeName);
			if (type == null) {
				log.info("No type '" + TLModelUtil.qualifiedName(moduleName, typeName) + "' found.", Log.WARN);
			} else {
				_util.addTypePartAnnotations(log, connection, type, partName, getConfig(), replace());
			}
		}
		if (tlModel != null) {
			try {
				addTypePartAnnotations(log, tlModel, moduleName, typeName, partName);
			} catch (MigrationException ex) {
				log.error("Unable to add annotations to type part '"
					+ TLModelUtil.qualifiedTypePartName(moduleName, typeName, partName) + "'.",
					ex);
				return false;
			}
		}

		log.info("Added annotation to type part '"
				+ TLModelUtil.qualifiedTypePartName(moduleName, typeName, partName) + "'.");
		return true;
	}

	private void addTypePartAnnotations(Log log, Document document, String moduleName, String typeName,
			String partName) throws MigrationException {
		Element type;
		try {
			Element module = MigrationUtils.getTLModuleOrFail(document, moduleName);
			type = MigrationUtils.getTLTypeOrFail(log, module, typeName);
		} catch (MigrationException ex) {
			log.info("No type '" + TLModelUtil.qualifiedName(moduleName, typeName) + "' found.", Log.WARN);
			return;
		}
		MigrationUtils.addTypePartAnnotations(log, type, partName, getConfig(), replace());
	}

	private void addTypeAnnotations(Log log, Document document, String moduleName, String typeName)
			throws MigrationException {
		Element module;
		try {
			module = MigrationUtils.getTLModuleOrFail(document, moduleName);
		} catch (MigrationException ex) {
			log.info("No module with name '" + moduleName + "' found.", Log.WARN);
			return;
		}
		MigrationUtils.addTypeAnnotations(log, module, typeName, getConfig(), replace());
	}

}
