/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.accesstoken.SecretTokens;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The one-time addresses a client of the MCP endpoint uploads files to.
 *
 * <p>
 * An address is {@link #ENDPOINT} followed by a random secret. {@link #issue(Person, String)} creates
 * the {@link AgentFile} waiting for the file and stores the {@link SecretTokens#hash(String) hash} of
 * the secret in it, so that an upload finds the file on every node of a cluster and the database
 * never holds an address. {@link #store(String, BinaryData)} puts the content into the file and
 * clears the hash in the same transaction, so that an address takes one file.
 * </p>
 *
 * <p>
 * The secret is the whole authentication of an upload: it is neither logged nor part of the message of an
 * exception.
 * </p>
 *
 * @see FileUploadTool
 * @see FileUploadServlet
 */
public final class FileUploads {

	/**
	 * Path of the upload addresses below the context path; the servlet mapping of
	 * {@link FileUploadServlet} in the module's {@code web-fragment.xml} must match it.
	 */
	public static final String ENDPOINT = "/mcp-upload";

	/** What the secret of an upload address starts with, see {@link SecretTokens#newToken(String)}. */
	public static final String SECRET_PREFIX = "tlup_";

	/**
	 * How often a file is stored anew, if another change of the same {@link AgentFile} was committed
	 * at the same time.
	 */
	private static final int MAX_ATTEMPTS = 5;

	private final long _addressValidity;

	private final long _fileValidity;

	private final AtomicBoolean _cleanUpScheduled = new AtomicBoolean();

	/**
	 * Creates a {@link FileUploads}.
	 *
	 * @param addressValidity
	 *        See {@link #addressValidity()}.
	 * @param fileValidity
	 *        See {@link #fileValidity()}.
	 */
	public FileUploads(long addressValidity, long fileValidity) {
		_addressValidity = addressValidity;
		_fileValidity = fileValidity;
	}

	/**
	 * How many milliseconds after its issue an upload to an address may begin.
	 */
	public long addressValidity() {
		return _addressValidity;
	}

	/**
	 * How many milliseconds after the issue of its address a file can be used.
	 */
	public long fileValidity() {
		return _fileValidity;
	}

	/**
	 * A file waiting for its content, and the secret of the address to send the content to.
	 *
	 * @param file
	 *        The file, not yet committed.
	 * @param secret
	 *        The secret of the address. Nothing else knows it.
	 */
	public record Issued(AgentFile file, String secret) {

		/** The path of the address below the context path. */
		public String path() {
			return ENDPOINT + '/' + secret;
		}

		/** Leaves out the secret, which must not get into a log. */
		@Override
		public String toString() {
			return Issued.class.getSimpleName();
		}
	}

	/**
	 * Creates a file waiting for its content, in the <em>ambient</em> transaction.
	 *
	 * @param owner
	 *        The account the file belongs to.
	 * @param fileName
	 *        The name of the file, see {@link UploadFileName}.
	 */
	public Issued issue(Person owner, String fileName) {
		long now = System.currentTimeMillis();
		String secret = SecretTokens.newToken(SECRET_PREFIX);
		AgentFile file = AgentFile.create(owner, fileName, null, new Date(now + _fileValidity));
		file.setUploadSecretHash(Secret.of(SecretTokens.hash(secret)));
		file.setUploadExpiresAt(new Date(now + _addressValidity));
		return new Issued(file, secret);
	}

	/**
	 * The file an upload to the address with the given secret may begin for.
	 *
	 * <p>
	 * Must be called in an interaction that does not belong to the caller of the address, e.g. a
	 * {@link ThreadContext#inSystemContext(Class, com.top_logic.basic.util.ComputationEx2) system
	 * context}.
	 * </p>
	 *
	 * @param secret
	 *        The secret a client presented.
	 * @return The file, or <code>null</code> if there is no such address, it has expired or was used,
	 *         or the account it belongs to does not exist or may not log in.
	 */
	public AgentFile find(String secret) {
		if (!SecretTokens.hasFormat(SECRET_PREFIX, secret)) {
			return null;
		}
		AgentFile file = waitingFile(secret);
		if (file == null && refetch()) {
			// Issued by another node of the cluster a moment ago.
			file = waitingFile(secret);
		}
		if (file == null) {
			return null;
		}
		Date expiresAt = file.getUploadExpiresAt();
		return expiresAt != null && expiresAt.after(new Date()) ? file : null;
	}

	/** Makes the changes visible that other nodes of the cluster committed. */
	private static boolean refetch() {
		try {
			kb().refetch();
			HistoryUtils.updateSessionRevision();
			return true;
		} catch (RefetchTimeout | KnowledgeBaseException ex) {
			Logger.warn("Could not update the knowledge base for an upload.", ex, FileUploads.class);
			return false;
		}
	}

	/**
	 * The file waiting for the content sent to the address with the given secret, if it can still be
	 * used by its owner.
	 */
	private static AgentFile waitingFile(String secret) {
		String hash = SecretTokens.hash(secret);
		Iterator<KnowledgeItem> hits =
			kb().getObjectsByAttribute(AgentFile.TABLE_NAME, AgentFile.UPLOAD_SECRET_HASH_ATTR, hash);
		if (!hits.hasNext()) {
			return null;
		}
		AgentFile file = hits.next().getWrapper();
		Secret stored = file.getUploadSecretHash();
		if (stored == null || !SecretTokens.constantTimeEquals(hash, stored.getValue())) {
			return null;
		}
		return !file.isExpired() && mayLogIn(file.getOwner()) ? file : null;
	}

	private static boolean mayLogIn(Person owner) {
		if (owner == null || !owner.tValid()) {
			return false;
		}
		try {
			Login.checkNotLocked(owner);
			return true;
		} catch (AccountLockedException ex) {
			return false;
		}
	}

	/**
	 * Stores the content sent to the address with the given secret and makes the address invalid.
	 *
	 * <p>
	 * An upload may take longer than the {@link #addressValidity()}, because only its begin is
	 * limited by it. It must end within the {@link #fileValidity()}.
	 * </p>
	 *
	 * @param secret
	 *        The secret {@link #find(String)} found a file for.
	 * @param content
	 *        The content of the file.
	 * @return The stored file, or <code>null</code> if another upload to the same address was stored
	 *         in the meantime, or the file expired. Nothing is stored then.
	 */
	public AgentFile store(String secret, BinaryData content) {
		int attempt = 1;
		while (true) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.TX_FILE_UPLOADED__NAME.fill(content.getName()))) {
				AgentFile file = waitingFile(secret);
				if (file == null) {
					return null;
				}
				file.setFile(content);
				file.setUploadSecretHash(null);
				file.setUploadExpiresAt(null);
				tx.commit();
				return file;
			} catch (KnowledgeBaseException | KnowledgeBaseRuntimeException ex) {
				// Another change of the file was committed first. If it was an upload to the same
				// address, the file no longer waits for a content.
				if (attempt++ >= MAX_ATTEMPTS || !refetch()) {
					throw ex instanceof KnowledgeBaseRuntimeException failure ? failure
						: new KnowledgeBaseRuntimeException(ex);
				}
			}
		}
	}

	/**
	 * Deletes the {@link #deleteExpiredFiles() expired files} soon, in a thread of its own.
	 *
	 * <p>
	 * The caller neither waits for it nor fails with it.
	 * </p>
	 */
	public void scheduleCleanUp() {
		if (!_cleanUpScheduled.compareAndSet(false, true)) {
			return;
		}
		try {
			SchedulerService.getInstance().execute(() -> {
				_cleanUpScheduled.set(false);
				try {
					ThreadContext.inSystemContext(FileUploads.class, FileUploads::deleteExpiredFiles);
				} catch (RuntimeException ex) {
					Logger.error("Deleting the expired files of the agents failed.", ex, FileUploads.class);
				}
			});
		} catch (RuntimeException ex) {
			_cleanUpScheduled.set(false);
			Logger.warn("Could not schedule deleting the expired files of the agents.", ex, FileUploads.class);
		}
	}

	/**
	 * Deletes every {@link AgentFile} that {@link AgentFile#isExpired() has expired}, each in a
	 * transaction of its own.
	 *
	 * <p>
	 * A file another node of the cluster deletes at the same time is skipped. Must be called in a
	 * {@link ThreadContext#inSystemContext(Class, com.top_logic.basic.util.ComputationEx2) system
	 * context}.
	 * </p>
	 */
	static void deleteExpiredFiles() {
		List<KnowledgeObject> candidates = kb().search(ExpressionFactory.queryUnresolved(
			ExpressionFactory.filter(
				ExpressionFactory.allOf(AgentFile.TABLE_NAME),
				ExpressionFactory.le(
					ExpressionFactory.attribute(AgentFile.TABLE_NAME, AgentFile.EXPIRES_AT_ATTR),
					ExpressionFactory.literal(new Date())))));
		for (KnowledgeObject candidate : candidates) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.TX_EXPIRED_FILE_DELETED)) {
				if (!candidate.isAlive()) {
					continue;
				}
				AgentFile file = candidate.getWrapper();
				if (!file.isExpired()) {
					continue;
				}
				file.tDelete();
				tx.commit();
			} catch (KnowledgeBaseException | KnowledgeBaseRuntimeException ex) {
				Logger.info("An expired file of an agent was changed or deleted concurrently: " + ex.getMessage(),
					FileUploads.class);
			}
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

}
