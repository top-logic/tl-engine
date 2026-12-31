/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.Reloadable;
import com.top_logic.basic.ReloadableManager;
import com.top_logic.basic.ReloadableManager.ReloadFailure;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions about the parts of the application that reload their configuration on
 * request, the {@link Reloadable}s registered with the {@link ReloadableManager}.
 *
 * <p>
 * A {@link Reloadable} is identified by its key, the {@link Reloadable#getName() name} it is
 * registered under. {@link #ofService(BasicRuntimeModule)} gives the key of a service that is a
 * {@link Reloadable}, {@link #reload(Collection)} reloads the {@link Reloadable}s given by their
 * keys and answers what became of each of them, including why a {@link Reloadable} could not be
 * reloaded. A key no {@link Reloadable} is registered under cannot be reloaded.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #reload(Collection)} is called <code>reloadableReload</code>. Reloading changes
 *           the state of the running application, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(ReloadableFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class ReloadableFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "reloadable";

	/**
	 * The key of the {@link Reloadable} a service is.
	 *
	 * @param module
	 *        The module of the service.
	 * @return The key the running instance of the service is registered under as
	 *         {@link Reloadable}, <code>null</code> if the service is not running, is no
	 *         {@link Reloadable} or is not registered as one.
	 */
	@Label("Key of the reloadable a service is")
	public static String ofService(BasicRuntimeModule<?> module) {
		if (module == null || !module.isActive()) {
			return null;
		}
		if (!(module.getImplementationInstance() instanceof Reloadable reloadable)) {
			return null;
		}
		String key = reloadable.getName();
		if (StringServices.isEmpty(key) || !manager().isReloadableRegistered(reloadable)) {
			return null;
		}
		return key;
	}

	/**
	 * Reloads the {@link Reloadable}s registered under the given keys.
	 *
	 * <p>
	 * A {@link Reloadable} whose reload fails does not keep the others from being reloaded.
	 * </p>
	 *
	 * @param keys
	 *        The keys of the {@link Reloadable}s to reload.
	 * @return Which {@link Reloadable}s were reloaded and why the others could not be. A key no
	 *         {@link Reloadable} is registered under counts as failed.
	 *
	 * @see ReloadableManager#reloadKnownReporting(Collection)
	 * @see ServicesPage#report(ActionValues)
	 */
	@Label("Reload reloadables")
	public static ReloadOutcome reload(Collection<String> keys) {
		List<String> given = keys == null ? List.of() : List.copyOf(keys);
		Map<String, ReloadFailure> failures =
			given.isEmpty() ? Map.of() : manager().reloadKnownReporting(given);
		List<String> reloaded = given.stream().filter(key -> !failures.containsKey(key)).toList();
		return new ReloadOutcome(reloaded, failures);
	}

	/**
	 * Whether a {@link Reloadable} could not be reloaded.
	 *
	 * @param outcome
	 *        The result of {@link #reload(Collection)}.
	 * @return Whether the outcome reports a failure, <code>false</code> without an outcome.
	 */
	@Label("Whether reloading failed")
	public static boolean failed(ReloadOutcome outcome) {
		return outcome != null && outcome.failed();
	}

	private static ReloadableManager manager() {
		return ReloadableManager.getInstance();
	}

}
