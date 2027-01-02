/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.sql.SQLException;
import java.util.Date;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.Log;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.col.ObjectFlag;
import com.top_logic.basic.config.XmlDateTimeFormat;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.db.schema.properties.DBPropertiesSchema;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.util.ResKey;
import com.top_logic.doc.export.DocumentationImporter;
import com.top_logic.doc.export.TLDocExportImportConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.util.StartupHooks;

/**
 * Imports the application's documentation during startup.
 *
 * <p>
 * The import runs if a file of the documentation is newer than those of the last import, or if the
 * content of the pages without a content file has changed, see
 * {@link DocumentationImporter#getGeneratedContentHash()}.
 * </p>
 *
 * <p>
 * The import must run as {@link StartupHooks startup hook}, because it may require any service of
 * the application.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ImportDocumentation implements StartupAction {

	/**
	 * Property name in {@link DBPropertiesSchema#TABLE_NAME} that holds the timestamp of the most
	 * recent documentation file that was imported.
	 *
	 * <p>
	 * The name refers to the former service class, so that existing installations do not import the
	 * documentation again.
	 * </p>
	 */
	public static final String LAST_IMPORT_TIME_PROPERTY = "com.top_logic.doc.ImportDocumentationModule.lastImport";

	/**
	 * Property name in {@link DBPropertiesSchema#TABLE_NAME} that holds the
	 * {@link DocumentationImporter#getGeneratedContentHash() digest of the generated content} that was
	 * imported last.
	 */
	public static final String GENERATED_CONTENT_HASH_PROPERTY =
		"com.top_logic.doc.ImportDocumentation.generatedContentHash";

	@Override
	public void perform() {
		try {
			updateDocumentationFromFS(new LogProtocol(ImportDocumentation.class));
		} catch (RuntimeException ex) {
			Logger.error("Cannot import documentation: " + ex.getMessage(), ex, ImportDocumentation.class);
		}
	}

	private void updateDocumentationFromFS(Log log) {
		String rootPath = TLDocExportImportConstants.ROOT_RELATIVE_PATH;
		Date lastDocModification = lastDocumentationModification();
		if (lastDocModification == null) {
			// No Documentation found.
			log.info("No documentation to import found in " + rootPath);
			return;
		}
		DocumentationImporter importer = createImporter(rootPath);
		Date lastImport = readImportDate(log);
		String contentHash = importer.getGeneratedContentHash();
		boolean filesChanged = lastImport == null || lastImport.before(lastDocModification);
		if (filesChanged || !contentHash.equals(readProperty(log, GENERATED_CONTENT_HASH_PROPERTY))) {
			ResKey commitMessage = I18NConstants.UPDATE_DOCUMENTATION_FROM_FS__DATE
				.fill(XmlDateTimeFormat.formatTimeStamp(lastDocModification.getTime()));
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(commitMessage)) {
				importDocumentation(log, importer);
				tx.commit();
			}
			storeProperty(log, LAST_IMPORT_TIME_PROPERTY, format(lastDocModification));
			storeProperty(log, GENERATED_CONTENT_HASH_PROPERTY, contentHash);
		} else {
			log.info(
				"Last documentation modification " + lastDocModification + " not after last import " + lastImport
					+ ", generated content unchanged.",
				Protocol.VERBOSE);
			log.info("No documentation change detected.");
		}
	}

	/**
	 * Creates the importer for the documentation below the given resource path.
	 */
	protected DocumentationImporter createImporter(String rootPath) {
		return new DocumentationImporter(rootPath);
	}

	private void importDocumentation(Log log, DocumentationImporter importer) {
		log.info("Import documentation from path '" + importer.getDocRootResourcePath() + "'.");
		importer.setMissingDocumentationHandler(locale -> {
			log.info("No data for locale " + locale.getLanguage() + " for import available.");

		});
		importer.doImport(log);
		log.info("Documentation updated.");
	}

	private Date lastDocumentationModification() {
		ObjectFlag<FileTime> lastModified = new ObjectFlag<>(null);

		for (Path path : FileManager.getInstance().getPaths()) {
			Path docPath = path.resolve("doc");
			if (Files.exists(docPath)) {
				updateLastModified(lastModified, docPath);
			}
		}

		if (lastModified.get() == null) {
			return null;
		} else {
			return new Date(lastModified.get().toMillis());
		}
	}

	private void updateLastModified(ObjectFlag<FileTime> lastModified, Path root) {
		FileUtilities.walkFileTree(root, new SimpleFileVisitor<Path>() {

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
				FileVisitResult result = super.visitFile(file, attrs);
				FileTime fileModification = attrs.lastModifiedTime();
				FileTime tmp = lastModified.get();
				if (tmp == null || tmp.compareTo(fileModification) < 0) {
					lastModified.set(fileModification);
				}
				return result;
			}

		});
	}

	private Date readImportDate(Log log) {
		String storedDate = readProperty(log, LAST_IMPORT_TIME_PROPERTY);
		if (storedDate == null) {
			return null;
		}
		try {
			return parse(storedDate);
		} catch (NumberFormatException ex) {
			log.error("Unable to get last documentation import time", ex);
			return null;
		}
	}

	private String readProperty(Log log, String property) {
		PooledConnection connection = connectionPool().borrowReadConnection();
		try {
			return DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, property);
		} catch (SQLException ex) {
			log.error("Unable to read property '" + property + "' of the last documentation import.", ex);
			return null;
		} finally {
			connectionPool().releaseReadConnection(connection);
		}
	}

	private void storeProperty(Log log, String property, String value) {
		PooledConnection connection = connectionPool().borrowWriteConnection();
		try {
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, property, value);
			connection.commit();
		} catch (SQLException ex) {
			log.error("Unable to store property '" + property + "' of the documentation import.", ex);
		} finally {
			connectionPool().releaseWriteConnection(connection);
		}
	}

	private Date parse(String date) throws NumberFormatException {
		return new Date(Long.parseLong(date));
	}

	private String format(Date date) {
		return Long.toString(date.getTime());
	}

	private ConnectionPool connectionPool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

}
