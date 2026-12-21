/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.i18n.log.BufferingI18NLog;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.InitialDataSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.util.model.ModelService;

/**
 * The instances of a type held in a file of the application's data folder
 * {@link InitialDataSetup#DATA_PATH}, transferred between that file and the running application.
 *
 * <p>
 * During development, {@link #exportInstances(TLClass)} writes the objects edited in the application
 * into the source tree, and {@link #importInstances()} replaces the objects of the application by
 * the ones the file holds. The objects are identified by their
 * {@link NameBasedInstanceResolver#NAME_ATTRIBUTE name}, see {@link NameBasedInstanceResolver}.
 * </p>
 *
 * <p>
 * Both operations report their outcome to the user through the {@link InfoService}.
 * </p>
 */
public class DataFolderInstances {

	private final String _fileName;

	/**
	 * Creates a {@link DataFolderInstances}.
	 *
	 * @param fileName
	 *        Name of the file in the data folder, e.g. <code>agents.objects.xml</code>.
	 */
	public DataFolderInstances(String fileName) {
		_fileName = fileName;
	}

	/**
	 * Writes all instances of the given type to the file in the source tree of the application.
	 *
	 * <p>
	 * The next startup of the application imports the file. An instance that is part of another
	 * object belongs to the data of that object and is not written.
	 * </p>
	 *
	 * @param type
	 *        The type whose instances are exported, including the instances of its specializations.
	 * @return Whether the file was written. A failure is reported to the user. If the content could
	 *         not be produced, the file is unchanged.
	 */
	public boolean exportInstances(TLClass type) {
		File targetFile = FileManager.getInstance().getIDEFile(resource());
		if (targetFile == null) {
			Logger.error("No source folder to export to: " + resource(), DataFolderInstances.class);
			InfoService.showError(I18NConstants.EXPORT_TO_DEV_ENV_ERROR);
			return false;
		}

		try {
			// The content is produced completely before the file is touched, so that a failing export
			// does not leave a truncated file.
			BinaryData data = BinaryDataFactory.createBinaryData(StreamUtilities.readStreamContents(export(type)));
			FileManager.getInstance().createData(resource(), data);
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to export instances to: " + targetFile, ex, DataFolderInstances.class);
			InfoService.showError(I18NConstants.EXPORT_TO_DEV_ENV_ERROR);
			return false;
		}

		recordLoaded(false);

		InfoService.showInfo(I18NConstants.EXPORT_TO_DEV_ENV_SUCCESS);
		return true;
	}

	/**
	 * The content of the file for the current instances of the given type.
	 *
	 * <p>
	 * Each type occurring among the instances gets its resolver in the file, so that the import finds
	 * the instances of a specialization, too.
	 * </p>
	 */
	BinaryDataSource export(TLClass type) {
		NameBasedInstanceResolver resolver = new NameBasedInstanceResolver();
		XMLInstanceExporter exporter = new XMLInstanceExporter();
		exporter.addResolver(type, resolver);

		List<TLObject> instances = new ArrayList<>();
		for (TLObject instance : MetaElementUtil.getAllInstancesOf(type, TLObject.class)) {
			if (instance.tContainer() != null) {
				// Part of another object: created anew from the file, it would lose its container.
				continue;
			}
			instances.add(instance);
			exporter.addResolver((TLClass) instance.tType(), resolver);
		}
		instances.sort(Comparator.comparing(
			instance -> (String) instance.tValueByName(NameBasedInstanceResolver.NAME_ATTRIBUTE),
			Comparator.nullsFirst(Comparator.naturalOrder())));
		return exporter.exportInstances(_fileName, instances);
	}

	/**
	 * Replaces the instances of the running application by the ones the file holds.
	 *
	 * <p>
	 * An object of the application with the name of an object in the file is deleted and created
	 * anew from the file, so an object a display holds may be a deleted one afterwards. An object
	 * whose name the file does not hold is left alone. A restart does not import the file a second
	 * time.
	 * </p>
	 *
	 * @return Whether the import was performed, also if it reported problems with single objects.
	 */
	public boolean importInstances() {
		String resource = resource();
		BinaryData data = FileManager.getInstance().getDataOrNull(resource);
		if (data == null) {
			// Expected before the first export: point the user to the export instead of failing.
			Logger.info("No initial-data file to import yet: " + resource, DataFolderInstances.class);
			InfoService.showWarning(I18NConstants.IMPORT_FROM_DEV_ENV_NO_DATA);
			return false;
		}

		ObjectsConf objects;
		try {
			objects = XMLInstanceImporter.loadConfig(data);
		} catch (ConfigurationException ex) {
			Logger.error("Cannot parse initial-data file: " + resource, ex, DataFolderInstances.class);
			InfoService.showError(I18NConstants.IMPORT_FROM_DEV_ENV_PARSE_ERROR);
			return false;
		}

		ImportOutcome outcome;
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			ModelService modelService = ModelService.getInstance();
			outcome = runImport(objects, modelService.getModel(), modelService.getFactory());
			tx.commit();
		} catch (RuntimeException ex) {
			Logger.error("Failed to re-import initial-data file: " + resource, ex, DataFolderInstances.class);
			InfoService.showError(I18NConstants.IMPORT_FROM_DEV_ENV_ERROR);
			return false;
		}

		recordLoaded(true);

		if (outcome.hasProblems()) {
			// The importer skips what it cannot import but still creates the rest.
			InfoService.showWarningList(
				I18NConstants.IMPORT_FROM_DEV_ENV_PARTIAL__PROBLEMS_TOTAL.fill(
					Integer.valueOf(outcome.problems().size()), Integer.valueOf(outcome.totalCount())),
				outcome.problems());
		} else {
			InfoService.showInfo(I18NConstants.IMPORT_FROM_DEV_ENV_SUCCESS);
		}
		return true;
	}

	/**
	 * Runs the importer for the given configuration, capturing per-object problems.
	 *
	 * <p>
	 * Must be called within an open {@link Transaction}; the caller is responsible for committing.
	 * </p>
	 *
	 * @param objects
	 *        The parsed object descriptions to import.
	 * @param model
	 *        The model the import is based on.
	 * @param factory
	 *        The factory used to create imported objects.
	 * @return The {@link ImportOutcome} describing what was imported and which objects had problems.
	 */
	static ImportOutcome runImport(ObjectsConf objects, TLModel model, TLFactory factory) {
		BufferingI18NLog problemLog = new BufferingI18NLog();
		XMLInstanceImporter importer = new XMLInstanceImporter(model, factory);
		importer.setLog(problemLog);

		List<TLObject> imported = importer.importInstances(objects);

		List<ResKey> problems = new ArrayList<>();
		for (BufferingI18NLog.Entry entry : problemLog.getEntries()) {
			if (entry.getLevel().is(Level.ERROR)) {
				problems.add(entry.getMessage());
			}
		}

		// Keep the full detail in the server log for developers.
		problemLog.forwardToApplicationLog(DataFolderInstances.class);

		return new ImportOutcome(imported.size(), problems);
	}

	/**
	 * Result of a {@link DataFolderInstances#runImport(ObjectsConf, TLModel, TLFactory)} call.
	 *
	 * @param totalCount
	 *        The number of top-level objects the import processed.
	 * @param problems
	 *        The problem messages reported while importing, one per skipped value or object.
	 */
	record ImportOutcome(int totalCount, List<ResKey> problems) {

		/**
		 * Whether any object could not be fully imported.
		 */
		boolean hasProblems() {
			return !problems().isEmpty();
		}
	}

	private String resource() {
		return InitialDataSetup.DATA_PATH + _fileName;
	}

	/**
	 * Records whether the next startup of the application skips the file.
	 *
	 * <p>
	 * A failure is only logged: the transfer itself succeeded.
	 * </p>
	 */
	private void recordLoaded(boolean loaded) {
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		try {
			PooledConnection connection = pool.borrowWriteConnection();
			try {
				InitialDataSetup.setLoaded(connection, _fileName, loaded);
				connection.commit();
			} finally {
				pool.releaseWriteConnection(connection);
			}
		} catch (SQLException ex) {
			Logger.warn("Could not record whether the initial-data file is loaded: " + resource(), ex,
				DataFolderInstances.class);
		}
	}

}
