/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Supplier;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.encryption.AuthenticatedEncryption;
import com.top_logic.basic.encryption.InvalidCipherTextException;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.secret.DatabaseSecretStore;
import com.top_logic.knowledge.secret.EncryptionKeySecret;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * The sign-ins of persons at MCP servers that run in the context of the person.
 *
 * <p>
 * A sign-in is a {@link McpSignInConnection}: who signed in at which server, how and when. A
 * person has at most one sign-in per server. Its tokens, {@link McpSignInTokens}, are kept in the
 * table {@link #SECRET_TABLE} outside the model, encrypted with {@link AuthenticatedEncryption}.
 * The encryption binds the cipher text to the person and the {@link McpSignInTarget target} of the
 * sign-in: a cipher text copied to the sign-in of another person or server, or into this table from
 * another store with the same key, does not decrypt. Nor does it decrypt once the address of the
 * server or the issuer of its sign-in changed.
 * </p>
 *
 * <p>
 * The key is read from the {@link SecretStoreService} on every use. By default it is the key of
 * the {@link DatabaseSecretStore}, see {@link Config#getKeySecret()}.
 * </p>
 *
 * <p>
 * The methods check no rights: the caller decides whether the acting account may see or remove a
 * sign-in. Only the MCP client of the application writes and reads the tokens. No method shows a
 * token: not in a result, not in an error and not in the log.
 * </p>
 *
 * @implNote Each write of the MCP client commits on its own, also when the calling thread is inside
 *           a transaction, e.g. the turn of a run: a run that removes a sign-in the server rejected
 *           must not hold the removal back until its turn commits, nor roll it back with its turn.
 *           Meanwhile the person signs in anew in a window, and the run reads this new sign-in. So
 *           such a write runs on a thread of its own, which the caller waits for. Only the removal
 *           of a sign-in by a person or an administrator, {@link #remove(McpSignInConnection)}, is
 *           part of the transaction of the caller. All methods may be called from a thread without
 *           context of the application, e.g. a thread of the MCP client library.
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ModelService.Module.class,
	SecretStoreService.Module.class,
})
@ServiceCategory.Of(AICategory.class)
@Label("MCP sign-ins")
public class McpSignInService extends ConfiguredManagedClass<McpSignInService.Config<?>> {

	/**
	 * Configuration options for {@link McpSignInService}.
	 */
	public interface Config<I extends McpSignInService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * @see #getKeySecret()
		 */
		String KEY_SECRET = "key-secret";

		/**
		 * Name of the secret holding the key that encrypts the tokens, the Base64 encoding of an
		 * AES key of 128, 192 or 256 bits.
		 *
		 * <p>
		 * The default is the key of the secrets in the database, so that an installation with the
		 * {@link DatabaseSecretStore} needs no further key. Changing the key makes the stored
		 * sign-ins unreadable: the persons sign in again.
		 * </p>
		 */
		@Name(KEY_SECRET)
		@StringDefault(DatabaseSecretStore.DEFAULT_KEY_SECRET)
		String getKeySecret();

	}

	/**
	 * Name of the table holding the encrypted tokens, one row per {@link McpSignInConnection}.
	 */
	static final String SECRET_TABLE = "McpSignInSecret";

	/**
	 * Column of {@link #SECRET_TABLE} referencing the sign-in.
	 */
	static final String SIGN_IN_ATTR = "signIn";

	/**
	 * Column of {@link #SECRET_TABLE} holding the Base64 encoded cipher text of the tokens.
	 */
	static final String CIPHER_TEXT_ATTR = "cipherText";

	/**
	 * What the cipher texts of this service are for, part of the associated data of each, so that
	 * a cipher text of another use of the same key does not decrypt here.
	 */
	private static final String PURPOSE = McpSignInConnection.MCP_MODULE + ":" + McpSignInConnection.MCP_SIGN_IN_TYPE;

	/**
	 * Creates a {@link McpSignInService} from configuration.
	 */
	public McpSignInService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The running instance.
	 */
	public static McpSignInService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Whether the given person is signed in at the given server.
	 */
	public boolean isSignedIn(Person person, String server) {
		return getSignIn(person, server) != null;
	}

	/**
	 * The sign-in of the given person at the given server, or <code>null</code> if the person is
	 * not signed in there.
	 */
	public McpSignInConnection getSignIn(Person person, String server) {
		return ThreadContext.inContextOrSystem(McpSignInService.class, () -> lookup(person, server));
	}

	/**
	 * The sign-ins of the given person, at all servers.
	 */
	public List<McpSignInConnection> getSignIns(Person person) {
		return ThreadContext.inContextOrSystem(McpSignInService.class, () -> {
			List<McpSignInConnection> result = new ArrayList<>();
			Iterator<KnowledgeItem> rows =
				kb().getObjectsByAttribute(McpSignInConnection.TABLE, McpSignInConnection.PERSON_ATTR, person.tHandle());
			while (rows.hasNext()) {
				result.add(rows.next().getWrapper());
			}
			return result;
		});
	}

	/**
	 * Removes the sign-in of the given person at the given server together with its tokens, in a
	 * commit of its own.
	 *
	 * @return Whether the person was signed in there.
	 */
	public boolean remove(Person person, String server) {
		return inOwnCommit(() -> {
			McpSignInConnection signIn = lookup(person, server);
			if (signIn == null) {
				return false;
			}
			delete(signIn);
			return true;
		});
	}

	/**
	 * Removes the given sign-in together with its tokens, in the transaction of the caller if there
	 * is one.
	 *
	 * <p>
	 * The token stays valid at the service: only the person can revoke it there.
	 * </p>
	 */
	public void remove(McpSignInConnection signIn) {
		ThreadContext.inContextOrSystem(McpSignInService.class, () -> delete(signIn));
	}

	/**
	 * Signs the given person in at the given target: stores the tokens, replacing an earlier
	 * sign-in of the person at its server.
	 *
	 * @return The sign-in.
	 */
	McpSignInConnection signIn(Person person, McpSignInTarget target, McpSignInMethod method, McpSignInTokens tokens) {
		String server = target.server();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.SIGNED_IN__SERVER_PERSON.fill(server, person.getName()))) {
				McpSignInConnection signIn = lookup(person, server);
				if (signIn == null) {
					signIn = (McpSignInConnection) ModelService.getInstance().getFactory().createObject(signInType());
					signIn.tUpdateByName(McpSignInConnection.PERSON_ATTR, person);
					signIn.tUpdateByName(McpSignInConnection.SERVER_ATTR, server);
				}
				signIn.tUpdateByName(McpSignInConnection.METHOD_ATTR, method);
				signIn.tUpdateByName(McpSignInConnection.CREATED_AT_ATTR, new Date());
				writeTokens(signIn, target, tokens);
				tx.commit();
				return signIn;
			}
		});
	}

	/**
	 * Replaces the tokens of the sign-in of the given person at the given target after an OAuth
	 * renewal, if they are still the tokens the renewal started from. Method and time of the sign-in
	 * stay.
	 *
	 * <p>
	 * The renewal asks the authorization server between reading the tokens and storing the new ones.
	 * Meanwhile the person may have signed in anew, or another node renewed the tokens: then the
	 * stored tokens are newer than the renewed ones and stay. A commit of another node that this
	 * node has not read yet makes the commit fail as a concurrent change.
	 * </p>
	 *
	 * @param expected
	 *        The tokens the renewal started from.
	 * @param renewed
	 *        The new tokens.
	 * @return The tokens stored now: the renewed ones, or the newer ones that were stored meanwhile.
	 *         <code>null</code> if the person is not signed in there any more, e.g. because the
	 *         person removed the sign-in meanwhile; then nothing is stored.
	 */
	McpSignInTokens replaceTokens(Person person, McpSignInTarget target, McpSignInTokens expected,
			McpSignInTokens renewed) {
		String server = target.server();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.REPLACED_TOKENS__SERVER_PERSON.fill(server, person.getName()))) {
				McpSignInConnection signIn = lookup(person, server);
				McpSignInTokens stored = signIn == null ? null : storedTokens(signIn, person, target);
				if (stored == null || !stored.equals(expected)) {
					return stored;
				}
				writeTokens(signIn, target, renewed);
				tx.commit();
				return renewed;
			}
		});
	}

	/**
	 * Removes the sign-in of the given person at the given target together with its tokens, if
	 * its tokens are still the given ones, e.g. after the authorization server refused to renew
	 * them.
	 *
	 * <p>
	 * Newer tokens, of a new sign-in of the person or of a renewal on another node, stay, as for
	 * {@link #replaceTokens(Person, McpSignInTarget, McpSignInTokens, McpSignInTokens)}.
	 * </p>
	 *
	 * @param expected
	 *        The tokens that are of no use any more.
	 * @return The tokens stored now: <code>null</code> if the sign-in is removed or was removed
	 *         before, else the newer tokens that stay.
	 */
	McpSignInTokens remove(Person person, McpSignInTarget target, McpSignInTokens expected) {
		String server = target.server();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.REMOVED_SIGN_IN__SERVER_PERSON.fill(server, person.getName()))) {
				McpSignInConnection signIn = lookup(person, server);
				McpSignInTokens stored = signIn == null ? null : storedTokens(signIn, person, target);
				if (stored != null && !stored.equals(expected)) {
					return stored;
				}
				if (signIn != null) {
					// The row of the tokens goes with it: its reference deletes its referer.
					signIn.tDelete();
					tx.commit();
				}
				return null;
			}
		});
	}

	/**
	 * The tokens of the sign-in of the given person at the given target.
	 *
	 * @return The tokens, or <code>null</code> if the person is not signed in at its server.
	 * @throws NotAuthenticException
	 *         If the stored tokens do not decrypt for this person and target, e.g. because they
	 *         were stored for another address of the server. The error names the person and the
	 *         server, never a token.
	 * @throws KeyUnavailableException
	 *         If the key of the sign-ins is not available.
	 */
	McpSignInTokens tokens(Person person, McpSignInTarget target) {
		String cipherText = ThreadContext.inContextOrSystem(McpSignInService.class, () -> {
			McpSignInConnection signIn = lookup(person, target.server());
			return signIn == null ? null : cipherText(signIn);
		});
		if (cipherText == null) {
			return null;
		}
		return decrypt(person, target, cipherText);
	}

	private McpSignInTokens storedTokens(McpSignInConnection signIn, Person person, McpSignInTarget target) {
		String cipherText = cipherText(signIn);
		return cipherText == null ? null : decrypt(person, target, cipherText);
	}

	private String cipherText(McpSignInConnection signIn) {
		KnowledgeItem row = secretRow(signIn);
		return row == null ? null : (String) row.getAttributeValue(CIPHER_TEXT_ATTR);
	}

	/**
	 * Runs the given write so that it commits on its own, see the class comment.
	 *
	 * <p>
	 * On a thread inside a transaction, the write runs on a thread of its own in a system context,
	 * and the caller waits for it: a nested transaction would commit only with the transaction of
	 * the caller. Otherwise it runs on the calling thread, which first reads the newest commits, so
	 * that the write starts from what other threads stored meanwhile.
	 * </p>
	 */
	private static <T> T inOwnCommit(Supplier<T> write) {
		if (!holdsTransaction()) {
			return ThreadContext.inContextOrSystem(McpSignInService.class, () -> {
				catchUpWithCommits();
				return write.get();
			});
		}
		FutureTask<T> task = new FutureTask<>(() -> ThreadContext.inSystemContext(McpSignInService.class, write::get));
		Thread thread = new Thread(task, "mcp-sign-in-store");
		thread.setDaemon(true);
		thread.start();
		try {
			// Not ended by the stop of a run: the write is short, and it is done either way.
			return task.get();
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException("Interrupted while a change of the MCP sign-ins was stored.");
		} catch (ExecutionException ex) {
			if (ex.getCause() instanceof RuntimeException failure) {
				throw failure;
			}
			if (ex.getCause() instanceof Error error) {
				throw error;
			}
			throw new IllegalStateException(ex.getCause());
		}
	}

	/**
	 * Whether the calling thread has a transaction of the knowledge base open.
	 */
	private static boolean holdsTransaction() {
		return ThreadContextManager.getSubSession() != null && kb() instanceof DBKnowledgeBase db
			&& db.getCurrentDBContext() != null;
	}

	/**
	 * Moves the view of the calling thread to the newest commit. Only called without an open
	 * transaction, so there is nothing to merge.
	 */
	private static void catchUpWithCommits() {
		try {
			HistoryUtils.updateSessionRevision();
		} catch (MergeConflictException ex) {
			throw new IllegalStateException("No transaction is open, so no change of it conflicts.", ex);
		}
	}

	private McpSignInConnection lookup(Person person, String server) {
		Iterator<KnowledgeItem> rows = kb().getObjectsByAttribute(McpSignInConnection.TABLE,
			new String[] { McpSignInConnection.PERSON_ATTR, McpSignInConnection.SERVER_ATTR },
			new Object[] { person.tHandle(), server });
		return rows.hasNext() ? rows.next().getWrapper() : null;
	}

	private void delete(McpSignInConnection signIn) {
		String server = signIn.getServer();
		String person = signIn.getPerson().getName();
		try (Transaction tx = kb().beginTransaction(I18NConstants.REMOVED_SIGN_IN__SERVER_PERSON.fill(server, person))) {
			// The row of the tokens goes with it: its reference deletes its referer.
			signIn.tDelete();
			tx.commit();
		}
	}

	private void writeTokens(McpSignInConnection signIn, McpSignInTarget target, McpSignInTokens tokens) {
		String cipherText = encrypt(signIn.getPerson(), target, tokens);
		KnowledgeItem row = secretRow(signIn);
		if (row == null) {
			kb().createKnowledgeItem(SECRET_TABLE,
				Map.<String, Object> of(SIGN_IN_ATTR, signIn.tHandle(), CIPHER_TEXT_ATTR, cipherText).entrySet(),
				KnowledgeItem.class);
		} else {
			row.setAttributeValue(CIPHER_TEXT_ATTR, cipherText);
		}
	}

	private KnowledgeItem secretRow(McpSignInConnection signIn) {
		return (KnowledgeItem) kb().getObjectByAttribute(SECRET_TABLE, SIGN_IN_ATTR, signIn.tHandle());
	}

	private String encrypt(Person person, McpSignInTarget target, McpSignInTokens tokens) {
		byte[] plainText = tokens.encode();
		try {
			return Base64.getEncoder().encodeToString(encryption().encrypt(plainText, associatedData(person, target)));
		} finally {
			Arrays.fill(plainText, (byte) 0);
		}
	}

	private McpSignInTokens decrypt(Person person, McpSignInTarget target, String cipherText) {
		String server = target.server();
		// Outside the catch below: a missing key says nothing about the stored tokens.
		AuthenticatedEncryption encryption = encryption();
		byte[] plainText;
		try {
			plainText = encryption.decrypt(Base64.getDecoder().decode(cipherText), associatedData(person, target));
		} catch (InvalidCipherTextException | IllegalArgumentException ex) {
			throw notAuthentic(person, server);
		}
		try {
			return McpSignInTokens.decode(plainText);
		} catch (IOException ex) {
			throw notAuthentic(person, server);
		} finally {
			Arrays.fill(plainText, (byte) 0);
		}
	}

	/**
	 * The data each cipher text is bound to: the use of the key, the person and the target.
	 */
	private static byte[] associatedData(Person person, McpSignInTarget target) {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(buffer)) {
			out.writeUTF(PURPOSE);
			out.writeUTF(person.tIdLocal().toExternalForm());
			out.writeUTF(target.server());
			out.writeUTF(target.resource());
			// Tells a missing issuer from an empty one.
			out.writeBoolean(target.issuer() != null);
			out.writeUTF(target.issuer() == null ? "" : target.issuer());
		} catch (IOException ex) {
			throw new AssertionError("Writing to memory does not fail.", ex);
		}
		return buffer.toByteArray();
	}

	private static NotAuthenticException notAuthentic(Person person, String server) {
		return new NotAuthenticException(
			I18NConstants.ERROR_SIGN_IN_NOT_AUTHENTIC__SERVER_PERSON.fill(server, person.getName()));
	}

	private AuthenticatedEncryption encryption() {
		try {
			return EncryptionKeySecret.encryption(getConfig().getKeySecret());
		} catch (I18NRuntimeException ex) {
			throw new KeyUnavailableException(ex);
		}
	}

	private static TLClass signInType() {
		return (TLClass) TLModelUtil.findType(McpSignInConnection.MCP_MODULE, McpSignInConnection.MCP_SIGN_IN_TYPE);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The stored tokens of a sign-in do not decrypt for its person and server: they were changed,
	 * encrypted with another key, or belong to another sign-in.
	 *
	 * <p>
	 * Such a sign-in is of no use to the person, as one the server rejected is.
	 * </p>
	 */
	static final class NotAuthenticException extends I18NRuntimeException {

		NotAuthenticException(ResKey message) {
			super(message);
		}

	}

	/**
	 * The key of the sign-ins is not available: no secret is named, the secret is missing, or it
	 * holds no key.
	 *
	 * <p>
	 * An error of the installation that the person cannot fix by signing in again. The stored
	 * sign-ins stay: they are usable again once the key is back. The message names the secret,
	 * never its value.
	 * </p>
	 */
	static final class KeyUnavailableException extends I18NRuntimeException {

		KeyUnavailableException(I18NRuntimeException cause) {
			super(cause.getErrorKey(), cause);
		}

	}

	/**
	 * Module of {@link McpSignInService}.
	 */
	public static final class Module extends TypedRuntimeModule<McpSignInService> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<McpSignInService> getImplementation() {
			return McpSignInService.class;
		}
	}

}
