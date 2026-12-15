/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.sql.SQLException;
import java.util.List;
import java.util.function.Predicate;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.model.TLModel;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.util.StartupHooks;
import com.top_logic.util.model.ModelService;

/**
 * Loads initial application data from XML files in <code>WEB-INF/data</code> on first startup.
 *
 * <p>
 * Initial data files can be produced by {@link XMLInstanceExporter} or in the UI from the export
 * command in the instance editor.
 * </p>
 * 
 * <p>
 * The import must run as {@link StartupHooks startup hook}, because the imported data may require
 * any service of the application.
 * </p>
 */
public class InitialDataSetup implements StartupAction {

	/**
	 * Path of the folder the initial data files are read from, with trailing slash.
	 */
	public static final String DATA_PATH = "/WEB-INF/data/";

	/**
	 * File name suffix required for initial data files to be automatically picked up.
	 */
	public static final String FILE_SUFFIX = ".objects.xml";

	/**
	 * Prefix of the name of the {@link DBProperties#GLOBAL_PROPERTY global property} recording that
	 * a file was loaded. The name of the file follows.
	 */
	private static final String LOADED_PROPERTY_PREFIX = "initial-data.";

	/**
	 * Value of the property recording that a file was loaded.
	 */
	private static final String LOADED = "loaded";

	@Override
	public void perform() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		PooledConnection readCon = pool.borrowReadConnection();

		Predicate<? super String> requiresLoading = name -> {
			try {
				return DBProperties.getProperty(readCon, DBProperties.GLOBAL_PROPERTY,
					LOADED_PROPERTY_PREFIX + name) == null;
			} catch (SQLException ex) {
				Logger.error("Cannot test whether data is already loaded.", ex, InitialDataSetup.class);
				return false;
			}
		};

		List<String> resourceNames;
		try {
			resourceNames = FileManager.getInstance()
				.getResourcePaths(DATA_PATH)
				.stream()
				.map(s -> s.substring(DATA_PATH.length()))
				.filter(s -> s.endsWith(FILE_SUFFIX))
				.filter(requiresLoading)
				.sorted()
				.toList();
		} finally {
			pool.releaseReadConnection(readCon);
		}

		if (!resourceNames.isEmpty()) {
			try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.INITIAL_IMPORT)) {
				CommitContext commitContext = KBUtils.getCurrentContext(kb);
				PooledConnection commitCon = commitContext.getConnection();

				for (String name : resourceNames) {
					String resource = DATA_PATH + name;
					Logger.info("Loading initial data: " + resource, InitialDataSetup.class);

					try {
						BinaryData data = FileManager.getInstance().getData(resource);
						ObjectsConf config = XMLInstanceImporter.loadConfig(data);
						ModelService modelService = ModelService.getInstance();
						TLModel model = modelService.getModel();
						TLFactory factory = modelService.getFactory();
						XMLInstanceImporter importer = new XMLInstanceImporter(model, factory);
						importer.importInstances(config);
					} catch (ConfigurationException ex) {
						Logger.error("Cannot load initial data: " + resource, ex, InitialDataSetup.class);
					}

					try {
						setLoaded(commitCon, name, true);
					} catch (SQLException ex) {
						Logger.error("Cannot mark as loaded: " + resource, ex, InitialDataSetup.class);
					}
				}

				tx.commit();
			}
		}

	}

	/**
	 * Records whether the initial data file of the given name is loaded.
	 *
	 * <p>
	 * The next startup loads each file that is not recorded as loaded. The change is effective with
	 * the commit of the given connection.
	 * </p>
	 *
	 * @param connection
	 *        The connection to write the record with.
	 * @param fileName
	 *        Name of the file in {@link #DATA_PATH}.
	 * @param loaded
	 *        Whether the file counts as loaded.
	 */
	public static void setLoaded(PooledConnection connection, String fileName, boolean loaded) throws SQLException {
		DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, LOADED_PROPERTY_PREFIX + fileName,
			loaded ? LOADED : null);
	}

}
