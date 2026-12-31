/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretReference;
import com.top_logic.basic.credential.SecretReferences;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.label.I18NClassNameProvider;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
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
 * {@link SecretStoreService}, where it {@link #storable(SecretReference) can be stored};
 * {@link #storeProblem(SecretReference)} and {@link #removeProblem(SecretReference)} tell why
 * not. The secret is neither returned nor logged nor put into a message.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #references()} is called <code>secretReferences</code>. The functions read the
 *           configuration of the services, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(SecretFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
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
	 * Whether the given secret was absent from its source when it was read, although the
	 * application needs it.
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
	 * Whether the given secret was absent from its source when it was read, but the application is
	 * configured to work without it.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether the status is {@link SecretReference.Status#OPTIONAL}, <code>false</code>
	 *         without a reference.
	 */
	@Label("Whether a secret is not set, but optional")
	public static boolean optional(SecretReference reference) {
		return reference != null && reference.getStatus() == SecretReference.Status.OPTIONAL;
	}

	/**
	 * Why the given secret cannot be written from the application, so that the service referring
	 * to it receives the written value.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The reason, <code>null</code> if the reference gives the secret by its
	 *         {@link SecretReference#getSecretName() name} and the {@link SecretStoreService} can
	 *         store a secret of this name.
	 *
	 * @see #store(SecretReference, String)
	 * @see SecretStoreService#storeSecretProblem(String, SecretPhase)
	 */
	@Label("Why a secret cannot be written")
	@SideEffectFree
	public static ResKey storeProblem(SecretReference reference) {
		String name = reference == null ? null : reference.getSecretName();
		if (name == null) {
			return I18NConstants.ERROR_SECRET_NOT_NAMED;
		}
		return SecretStoreService.storeSecretProblem(name, reference.getPhase());
	}

	/**
	 * Why the given secret cannot be removed from the application.
	 *
	 * <p>
	 * A secret that cannot be {@link #storeProblem(SecretReference) written} cannot be removed
	 * either. A secret that can be written is removable only while the writable store holds it.
	 * </p>
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return The reason, <code>null</code> if {@link #remove(SecretReference)} removes the secret
	 *         the service referring to it receives.
	 *
	 * @see #remove(SecretReference)
	 * @see SecretStoreService#canRemoveSecret(String, SecretPhase)
	 */
	@Label("Why a secret cannot be removed")
	@SideEffectFree
	public static ResKey removeProblem(SecretReference reference) {
		ResKey storeProblem = storeProblem(reference);
		if (storeProblem != null) {
			return storeProblem;
		}
		if (!SecretStoreService.canRemoveSecret(reference.getSecretName(), reference.getPhase())) {
			return I18NConstants.ERROR_SECRET_NOT_IN_WRITABLE_STORE;
		}
		return null;
	}

	/**
	 * Whether the given secret can be written from the application, so that the service referring
	 * to it receives the written value.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether there is no reason against writing the secret.
	 *
	 * @see #storeProblem(SecretReference)
	 */
	@Label("Whether a secret can be written")
	@SideEffectFree
	public static boolean storable(SecretReference reference) {
		return storeProblem(reference) == null;
	}

	/**
	 * Whether the given secret can be removed from the application.
	 *
	 * @param reference
	 *        The reference to the secret.
	 * @return Whether there is no reason against removing the secret.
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
	 *         String, SecretPhase)}. No message contains the secret.
	 *
	 * @see #storable(SecretReference)
	 */
	@Label("Write a secret")
	public static void store(SecretReference reference, String secret) {
		String name = secretName(reference);
		if (StringServices.isEmpty(secret)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_VALUE);
		}
		SecretStoreService.storeSecret(name, secret, reference.getPhase());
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
	 *         If the secret cannot be removed, see {@link SecretStoreService#removeSecret(String,
	 *         SecretPhase)}.
	 *
	 * @see #storable(SecretReference)
	 */
	@Label("Remove a secret")
	public static boolean remove(SecretReference reference) {
		return SecretStoreService.removeSecret(secretName(reference), reference.getPhase());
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
