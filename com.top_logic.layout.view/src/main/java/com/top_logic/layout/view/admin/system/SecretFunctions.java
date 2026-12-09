/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.label.I18NClassNameProvider;
import com.top_logic.model.search.expr.config.operations.AdminOnly;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions about the secrets the service configurations of the application refer to:
 * what a view checking the secrets of an installation displays of them.
 *
 * <p>
 * {@link #references()} reads the secrets and checks each of them once, the other functions
 * describe one of these {@link SecretReference}s, e.g. the row of a table. None of them reveals a
 * secret. Every function describing a reference accepts no reference at all and answers with
 * nothing.
 * </p>
 *
 * <p>
 * {@link #store(SecretReference, String)} and {@link #remove(SecretReference)} write and remove
 * the secret of a reference that gives the secret by its name, through the
 * {@link SecretStoreService}, where it {@link #storable(SecretReference) can be stored}. The
 * secret is neither returned nor logged nor put into a message.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #references()} is called <code>secretReferences</code>. The functions read the
 *           configuration of the services, which only an administrator may inspect from a script
 *           entered interactively.
 */
@ScriptPrefix(SecretFunctions.PREFIX)
@AdminOnly
public class SecretFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "secret";

	/**
	 * The secrets in the configurations of all running services, each checked now whether it is
	 * available.
	 *
	 * @return The references to the secrets, a snapshot: the status of a reference is the one
	 *         found when it was read.
	 *
	 * @see SecretReferences#ofServices()
	 */
	@Label("Secrets of the services")
	public static List<SecretReference> references() {
		return SecretReferences.ofServices();
	}

	/**
	 * The label of the service in whose configuration the given secret is configured.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The label of the service, <code>null</code> without a reference.
	 */
	@Label("Service of a secret")
	public static String service(SecretReference reference) {
		if (reference == null) {
			return null;
		}
		BasicRuntimeModule<?> service = reference.getService();
		return service == null ? null : ServiceSnapshot.label(service);
	}

	/**
	 * The path of the property holding the given secret inside the configuration of its service.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The property names leading to the secret, <code>null</code> without a reference.
	 *
	 * @see SecretReference#getPath()
	 */
	@Label("Property of a secret")
	public static String path(SecretReference reference) {
		return reference == null ? null : reference.getPath();
	}

	/**
	 * The kind of source delivering the given secret.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The label of the implementation of the secret source, <code>null</code> without a
	 *         reference.
	 */
	@Label("Source of a secret")
	public static String kind(SecretReference reference) {
		return reference == null ? null : I18NClassNameProvider.INSTANCE.getLabel(reference.getKind());
	}

	/**
	 * How the source of the given secret identifies it, e.g. the name of the secret, the variable
	 * or the file.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The description, <code>null</code> without a reference or if the source cannot tell.
	 *
	 * @see SecretReference#getReference()
	 */
	@Label("Reference of a secret")
	public static String reference(SecretReference reference) {
		return reference == null ? null : text(reference.getReference());
	}

	/**
	 * What delivers the given secret given by its name: an override in the secret storage service,
	 * or the store of the installation.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The description, <code>null</code> without a reference or for a secret not given by
	 *         its name.
	 *
	 * @see SecretReference#getResolvedBy()
	 */
	@Label("What resolves a secret")
	public static String resolvedBy(SecretReference reference) {
		return reference == null ? null : text(reference.getResolvedBy());
	}

	/**
	 * Whether the given secret was available when it was read.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return What the user reads for the status, <code>null</code> without a reference.
	 *
	 * @see SecretReference#getStatus()
	 */
	@Label("Status of a secret")
	public static String status(SecretReference reference) {
		return reference == null ? null : text(ResKey.forEnum(reference.getStatus()));
	}

	/**
	 * Why the given secret is not available.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The message, <code>null</code> for an available secret and without a reference.
	 *
	 * @see SecretReference#getMessage()
	 */
	@Label("Problem of a secret")
	public static String message(SecretReference reference) {
		return reference == null ? null : text(reference.getMessage());
	}

	/**
	 * Whether the given secret was available when it was read.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether the status is {@link SecretReference.Status#AVAILABLE}, <code>false</code>
	 *         without a reference.
	 */
	@Label("Whether a secret is available")
	public static boolean available(SecretReference reference) {
		return reference != null && reference.getStatus() == SecretReference.Status.AVAILABLE;
	}

	/**
	 * Whether the given secret was absent from its source when it was read.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether the status is {@link SecretReference.Status#MISSING}, <code>false</code>
	 *         without a reference.
	 */
	@Label("Whether a secret is missing")
	public static boolean missing(SecretReference reference) {
		return reference != null && reference.getStatus() == SecretReference.Status.MISSING;
	}

	/**
	 * Why the given secret cannot be written from the application.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The one reason that applies, <code>null</code> if the secret can be written: the
	 *         reference does not give the secret by its {@link SecretReference#getSecretName()
	 *         name} (also without a reference), or the reason why the {@link SecretStoreService}
	 *         cannot store a secret of this name, e.g. an override configured for it or the
	 *         missing directory of the store.
	 *
	 * @see SecretStoreService#storeSecretProblem(String)
	 */
	@Label("Why a secret cannot be written")
	@SideEffectFree
	public static ResKey storeProblem(SecretReference reference) {
		String name = reference == null ? null : reference.getSecretName();
		if (name == null) {
			return I18NConstants.ERROR_SECRET_NOT_NAMED;
		}
		return SecretStoreService.storeSecretProblem(name);
	}

	/**
	 * Why the given secret cannot be removed from the application.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The one reason that applies, <code>null</code> if the secret can be removed: the
	 *         reason why it {@link #storeProblem(SecretReference) cannot be written}, or that the
	 *         writable store does not hold it.
	 *
	 * @see SecretStoreService#canRemoveSecret(String)
	 */
	@Label("Why a secret cannot be removed")
	@SideEffectFree
	public static ResKey removeProblem(SecretReference reference) {
		ResKey problem = storeProblem(reference);
		if (problem != null) {
			return problem;
		}
		return SecretStoreService.canRemoveSecret(reference.getSecretName()) ? null
			: I18NConstants.ERROR_SECRET_NOT_STORED;
	}

	/**
	 * Whether the given secret can be written from the application, so that the service referring
	 * to it receives the written value.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether there is no {@link #storeProblem(SecretReference) reason} against writing
	 *         the secret, <code>false</code> without a reference.
	 */
	@Label("Whether a secret can be written")
	@SideEffectFree
	public static boolean storable(SecretReference reference) {
		return storeProblem(reference) == null;
	}

	/**
	 * Whether the given secret can be removed from the application: it can be
	 * {@link #storable(SecretReference) written}, and the writable store holds it.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether {@link #remove(SecretReference)} removes the secret the service referring to
	 *         it receives, <code>false</code> without a reference.
	 *
	 * @see #removeProblem(SecretReference)
	 */
	@Label("Whether a secret can be removed")
	@SideEffectFree
	public static boolean removable(SecretReference reference) {
		return removeProblem(reference) == null;
	}

	/**
	 * Writes the given secret under the name the given reference gives it.
	 *
	 * <p>
	 * A secret stored before under this name is replaced. The reference itself still shows the
	 * status found when it was read, {@link #references()} reads the new one.
	 * </p>
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @param secret
	 *        The secret to write.
	 *
	 * @throws TopLogicException
	 *         If the reference does not give the secret by its name, or the secret is empty.
	 * @throws com.top_logic.basic.exception.I18NRuntimeException
	 *         If the secret cannot be stored, see {@link SecretStoreService#storeSecret(String,
	 *         String)}. No message contains the secret.
	 *
	 * @see #storable(SecretReference)
	 */
	@Label("Write a secret")
	public static void store(SecretReference reference, String secret) {
		String name = secretName(reference);
		if (StringServices.isEmpty(secret)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_VALUE);
		}
		SecretStoreService.storeSecret(name, secret);
	}

	/**
	 * Removes the secret stored under the name the given reference gives it.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether a secret was stored under the name.
	 *
	 * @throws TopLogicException
	 *         If the reference does not give the secret by its name.
	 * @throws com.top_logic.basic.exception.I18NRuntimeException
	 *         If the secret cannot be removed, see {@link SecretStoreService#removeSecret(String)}.
	 *
	 * @see #storable(SecretReference)
	 */
	@Label("Remove a secret")
	public static boolean remove(SecretReference reference) {
		return SecretStoreService.removeSecret(secretName(reference));
	}

	private static String secretName(SecretReference reference) {
		String name = reference == null ? null : reference.getSecretName();
		if (name == null) {
			throw new TopLogicException(I18NConstants.ERROR_SECRET_NOT_NAMED);
		}
		return name;
	}

	private static String text(ResKey key) {
		return key == null ? null : Resources.getInstance().getString(key);
	}

}
