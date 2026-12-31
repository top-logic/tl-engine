/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.configured.I18NConstants.ERROR_CAN_CALL_NO_CALL__EXPR;
import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.config.operations.security.I18NConstants.ERROR_NOT_A_ROLE__VAL_EXPR;
import static com.top_logic.model.search.expr.config.operations.security.I18NConstants.ERROR_NO_SUCH_ACCOUNT__VAL_EXPR;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.configured.ConfiguredTLScriptFunctions;
import com.top_logic.model.search.configured.ConfiguredScript;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions checking the rights of the current user.
 */
@ScriptPrefix("")
public class AccessFunctions extends TLScriptFunctions {

	/**
	 * Checks whether the currently logged-in user is allowed to read the given object and returns a
	 * boolean.
	 *
	 * <p>
	 * In contrast to the implicit security enforcement when accessing attributes (which returns the
	 * empty value for a non-readable object), this function never fails and never filters. It lets a
	 * script branch explicitly on missing rights – for example to implement an alternative control
	 * flow for objects that must not be shown.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>all(`my.module:Contract`).filter(c -&gt; $c.canRead())</pre>
	 *
	 * <p>
	 * <b>Output:</b> All contracts that the logged-in user is allowed to read.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>if($contract.canRead(), $contract.get(`my.module:Contract#name`), "(not visible)")</pre>
	 *
	 * <p>
	 * <b>Output:</b> The contract name if it is readable, otherwise a placeholder – without
	 * provoking a permission error.
	 * </p>
	 *
	 * @param object
	 *        The object whose read access is checked.
	 * @return <code>true</code> if the current user may read the object, <code>false</code> otherwise (in
	 *         particular for <code>null</code>).
	 */
	@Label("Check read access to an object")
	@SideEffectFree
	public static boolean canRead(@Mandatory Object object) {
		return isAllowed(object, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to modify the given object
	 * (object-level write access) and returns a boolean.
	 *
	 * <p>
	 * The function never fails and never filters; it lets a script check write access up front
	 * instead of running into the permission error that a modifying operation would raise.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>all(`my.module:Contract`).filter(c -&gt; $c.canWrite())</pre>
	 *
	 * <p>
	 * <b>Output:</b> All contracts that the logged-in user is allowed to modify.
	 * </p>
	 *
	 * @param object
	 *        The object whose write access is checked.
	 * @return <code>true</code> if the current user may modify the object, <code>false</code> otherwise (in
	 *         particular for <code>null</code>).
	 */
	@Label("Check write access to an object")
	@SideEffectFree
	public static boolean canWrite(@Mandatory Object object) {
		return isAllowed(object, SimpleBoundCommandGroup.WRITE);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to delete the given object and returns
	 * a boolean.
	 *
	 * <p>
	 * The function never fails and never filters; it lets a script check delete access up front
	 * instead of running into the permission error that <code>delete</code> would raise for a
	 * non-deletable object.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>if($obsolete.canDelete(), $obsolete.delete(), null)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Deletes the object only if the logged-in user is allowed to – otherwise nothing
	 * happens, without a permission error.
	 * </p>
	 *
	 * @param object
	 *        The object whose delete access is checked.
	 * @return <code>true</code> if the current user may delete the object, <code>false</code> otherwise (in
	 *         particular for <code>null</code>).
	 */
	@Label("Check delete access to an object")
	@SideEffectFree
	public static boolean canDelete(@Mandatory Object object) {
		return isAllowed(object, SimpleBoundCommandGroup.DELETE);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to perform a custom business operation
	 * on the given object and returns a boolean.
	 *
	 * <p>
	 * The operation is referenced by its command group id (e.g. <code>"Approve"</code>). This is the
	 * generic check behind custom operations that go beyond read/write/delete. The function never
	 * fails (except when the named operation does not exist) and never filters.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$order.canExecute("Approve")</pre>
	 *
	 * <p>
	 * <b>Output:</b> Whether the logged-in user may approve the order.
	 * </p>
	 *
	 * @param object
	 *        The object on which the operation would be performed.
	 * @param operation
	 *        The id of the command group (operation) to check, e.g. a built-in group like
	 *        <code>"Delete"</code> or a custom one like <code>"Approve"</code>. Type: String.
	 * @return <code>true</code> if the current user may perform the operation on the object,
	 *         <code>false</code> otherwise. Fails if no command group with the given id exists.
	 */
	@Label("Check access to a custom operation")
	@SideEffectFree
	public static boolean canExecute(@Mandatory Object object, @Mandatory Object operation) {
		TLObject target = asTLObject(CALL, object);
		if (target == null) {
			return false;
		}
		String operationId = asString(operation);
		BoundCommandGroup group = CommandGroupRegistry.getInstance().getGroup(operationId);
		if (group == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_OPERATION__NAME_EXPR.fill(operationId, CALL));
		}
		return isAllowed(target, group);
	}

	private static boolean isAllowed(Object object, BoundCommandGroup operation) {
		TLObject target = asTLObject(CALL, object);
		return target != null
			&& ModelAccessRights.getInstance().isAllowed(TLFormObjectBase.editedObject(target), operation);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to read the given attribute of the
	 * given object and returns a boolean.
	 *
	 * <p>
	 * This is the attribute-level counterpart of <code>canRead</code>. The user needs both read
	 * access to the object and (if configured) the attribute-specific role. The function never fails
	 * and never filters.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * Reading an attribute the user may not read aborts a secured evaluation instead of delivering
	 * the empty value (see {@link ModelFunctions#get Missing read permission}). Use this function to
	 * treat such an
	 * attribute as empty, see the example below.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>if($contract.canReadAttribute(`my.module:Contract#volume`), $contract.get(`my.module:Contract#volume`), null)</pre>
	 *
	 * <p>
	 * <b>Output:</b> The contract volume if the logged-in user may read that attribute, otherwise
	 * <code>null</code>.
	 * </p>
	 *
	 * @param object
	 *        The object to check.
	 * @param attribute
	 *        The attribute (<code>TLStructuredTypePart</code>) whose read access is checked. Type:
	 *        Attribute.
	 * @return <code>true</code> if the current user may read the attribute on the object, <code>false</code>
	 *         otherwise.
	 */
	@Label("Check read access to an attribute")
	@SideEffectFree
	public static boolean canReadAttribute(@Mandatory Object object, @Mandatory Object attribute) {
		return isAllowed(object, attribute, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to modify the given attribute of the
	 * given object and returns a boolean.
	 *
	 * <p>
	 * This is the attribute-level counterpart of <code>canWrite</code> and the natural guard before
	 * a <code>set</code>: instead of running into the permission error that <code>set</code> raises
	 * for a non-writable attribute, a script can check first and branch. The function never fails
	 * and never filters.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>if($contract.canWriteAttribute(`my.module:Contract#status`), $contract.set(`my.module:Contract#status`, "done"), null)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Sets the status only if the logged-in user may write that attribute – otherwise
	 * nothing happens, without a permission error.
	 * </p>
	 *
	 * @param object
	 *        The object to check.
	 * @param attribute
	 *        The attribute (<code>TLStructuredTypePart</code>) whose write access is checked. Type:
	 *        Attribute.
	 * @return <code>true</code> if the current user may modify the attribute on the object,
	 *         <code>false</code> otherwise.
	 */
	@Label("Check write access to an attribute")
	@SideEffectFree
	public static boolean canWriteAttribute(@Mandatory Object object, @Mandatory Object attribute) {
		return isAllowed(object, attribute, SimpleBoundCommandGroup.WRITE);
	}

	private static boolean isAllowed(Object object, Object attribute, BoundCommandGroup operation) {
		TLObject target = asTLObject(CALL, object);
		if (target == null) {
			return false;
		}
		TLStructuredTypePart part = asTypePart(CALL, attribute);
		return ModelAccessRights.getInstance().isAllowed(TLContext.currentUser(),
			TLFormObjectBase.editedObject(target), part, operation);
	}

	/**
	 * Checks whether the currently logged-in user is allowed to create a new element in the given
	 * composition reference of the given parent object and returns a boolean.
	 *
	 * <p>
	 * The user needs the create right on the type of the new element in the context of the parent
	 * object and the write access to the composition reference (the same check that gates adding an
	 * element to the reference). By default, the type of the new element is the target type of the
	 * reference. If an element of a specialization is to be created, its type is given as third
	 * argument; then the create right on this specialization is checked. The function never filters
	 * and fails only if the given type is not compatible with the target type of the reference.
	 * </p>
	 *
	 * <p>
	 * The check is evaluated for the currently logged-in user and follows the same rules as the
	 * implicit permission enforcement: deny-by-default, role inheritance along the security
	 * hierarchy, and full access for administrators or executions in a system context.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$project.canCreate(`my.module:Project#milestones`)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Whether the logged-in user may add a milestone to the project.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>$project.canCreate(`my.module:Project#milestones`, `my.module:FinalMilestone`)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Whether the logged-in user may add a final milestone (a specialization of the
	 * milestone type) to the project.
	 * </p>
	 *
	 * @param parent
	 *        The container object that will hold the new element.
	 * @param reference
	 *        The composition reference (<code>TLStructuredTypePart</code>) into which the element is
	 *        created. Type: Attribute.
	 * @param type
	 *        The type of the element to create. Must be the target type of the reference or a
	 *        specialization of it. Type: Type. Default: The target type of the reference.
	 * @return <code>true</code> if the current user may create an element in the given reference of the
	 *         parent, <code>false</code> otherwise.
	 */
	@Label("Check create access in a reference")
	@SideEffectFree
	public static boolean canCreate(@Mandatory Object parent, @Mandatory Object reference, Object type) {
		TLObject container = asTLObject(CALL, parent);
		TLStructuredTypePart composition = asTypePart(CALL, reference);
		TLType createdType = asType(CALL, type);
		if (createdType != null && !(createdType instanceof TLClass
			&& TLModelUtil.isCompatibleType(composition.getType(), createdType))) {
			throw new TopLogicException(I18NConstants.ERROR_INCOMPATIBLE_CREATE_TYPE__TYPE_TARGET_REF_EXPR
				.fill(createdType, composition.getType(), composition, CALL));
		}
		return ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), container, composition,
			(TLClass) createdType);
	}

	/**
	 * Reports whether the currently logged-in user may make the given call of a configured TL-Script
	 * function, without making it. Only the arguments of the call are evaluated.
	 *
	 * <p>
	 * For a privileged script, the security object is computed and the command group is checked on
	 * it; for a collection of security objects, on every element. <code>null</code> and an empty
	 * collection deny the call. A plain configured function may always be called. Typical use: the
	 * executability of a command that calls a privileged function.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>canCall(approveMilestone($milestone))</pre>
	 *
	 * <p>
	 * <b>Output:</b> Whether the logged-in user may call the function <code>approveMilestone</code>
	 * with the given milestone.
	 * </p>
	 *
	 * @param call
	 *        A call of a configured TL-Script function. Anything else is a compile error. Type: Function
	 *        call.
	 * @return <code>true</code> if the current user may make the call, <code>false</code> otherwise.
	 */
	@Label("Check whether a function may be called")
	@SideEffectFree
	@CallDependent(CallCheck.class)
	public static boolean canCall(@Mandatory Object call) {
		throw new UnsupportedOperationException("Computed by " + CallCheck.class.getSimpleName() + ".");
	}

	/**
	 * {@link CallProperties} of {@link AccessFunctions#canCall(Object)}: Only the arguments of the call are
	 * evaluated, not the call itself.
	 */
	public static final class CallCheck implements CallProperties {
		@Override
		public void check(Expr call, SearchExpression[] arguments) throws ConfigurationException {
			if (!(arguments[0] instanceof FunctionCall checked && checked.getFunction() instanceof ConfiguredScript)) {
				throw error(ERROR_CAN_CALL_NO_CALL__EXPR, call);
			}
		}

		/** The check depends on the current user. */
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return false;
		}

		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			FunctionCall call = (FunctionCall) arguments[0];
			Object[] values = Arrays.stream(call.getArguments())
				.map(argument -> argument == null ? null : argument.eval(definitions))
				.toArray();
			return new Computed(Boolean.valueOf(ConfiguredTLScriptFunctions.Module.INSTANCE.getImplementationInstance()
				.isCallAllowed(call.getName(), values)));
		}
	}

	/**
	 * Filters a set of specialized objects so that only the elements on which the given user has one
	 * of the given roles are included.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>all(`myModule:MyType`).filterPermission("admin")</pre>
	 *
	 * <p>
	 * <b>Output:</b> All elements of the type <code>`myModule:MyType`</code> on which the logged-in
	 * user has the role <code>admin</code>.
	 * </p>
	 *
	 * @param objects
	 *        Set of business objects to be filtered. Type: Set of business objects.
	 * @param roles
	 *        Set of roles or role names. Type: Set of roles or role names.
	 * @param account
	 *        User for whom the specialist objects are to be filtered. Type:
	 *        <code>`tl.accounts:Person`</code>. Default: The logged-in user.
	 * @return All business objects in the given set on which the user has one of the given roles.
	 */
	@Label("Filter objects for authorizations")
	@SideEffectFree
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Collection<?> filterPermission(@Mandatory Object objects, @Mandatory Object roles, Object account) {
		Set<BoundObject> candidates = asCollection(objects).stream()
			.map(item -> asTLObjectNotNull(BoundObject.class, argument(0), item))
			.collect(Collectors.toSet());
		if (candidates.isEmpty()) {
			return Collections.emptyList();
		}
		Set<BoundedRole> requestedRoles =
			asCollection(roles).stream().map(AccessFunctions::asRole).collect(Collectors.toSet());
		return AccessManager.getInstance().getAllowedBusinessObjects(asAccount(account), requestedRoles, candidates);
	}

	private static BoundedRole asRole(Object value) {
		if (value instanceof BoundedRole role) {
			return role;
		}
		BoundedRole role = BoundedRole.getRoleByName(asString(value));
		if (role == null) {
			throw new TopLogicException(ERROR_NOT_A_ROLE__VAL_EXPR.fill(value, argument(1)));
		}
		return role;
	}

	private static Person asAccount(Object value) {
		if (value == null) {
			return TLContext.getContext().getPerson();
		}
		if (value instanceof String name) {
			Person account = Person.byName(name);
			if (account == null) {
				throw new TopLogicException(ERROR_NO_SUCH_ACCOUNT__VAL_EXPR.fill(value, argument(2)));
			}
			return account;
		}
		return asTLObject(Person.class, argument(2), value);
	}

	/**
	 * Applies the discover right of the logged-in user to a value and removes all business objects
	 * that the user is not allowed to discover.
	 *
	 * <p>
	 * Every object source in a secured TL-Script (references, referers, container, object functions)
	 * already delivers only objects the user may discover. <code>filterSecurity</code> remains as a
	 * safety net for values assembled from unsecured sources.
	 * </p>
	 *
	 * <p>
	 * The check is applied recursively:
	 * </p>
	 *
	 * <ul>
	 * <li>A single business object that the user must not discover becomes <code>null</code>.</li>
	 * <li>From a collection, the elements that must not be discovered are removed; the kind of
	 * collection (list or set) is preserved.</li>
	 * <li>Values that are not business objects (e.g. numbers or strings) remain unchanged.</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Usage</b>
	 * </p>
	 *
	 * <p>
	 * The <b>overall result</b> of a script does not have to be secured: it is filtered
	 * automatically when the application executes the script, unless security was explicitly
	 * switched off for that script. A trailing <code>filterSecurity</code> at the end of a script is
	 * therefore redundant.
	 * </p>
	 *
	 * <p>
	 * The function is needed to secure a value <em>within</em> an evaluation – e.g. a partial result
	 * that the script itself renders or passes on to another context. It should not be applied to
	 * every intermediate step: if used too early, subsequent steps may lose objects that are needed
	 * for the computation (e.g. for a filter), even though the final result itself would be
	 * discoverable.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>all(`myModule:Contract`).map(c -&gt; $c.get(`owner`)).filterSecurity()</pre>
	 *
	 * <p>
	 * <b>Output:</b> The owners of all contracts, restricted to the persons that the logged-in user
	 * is allowed to discover. In a secured script, the reference access already delivers only
	 * discoverable owners, so the call does not change the result there.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>$contract.get(`owner`).filterSecurity()</pre>
	 *
	 * <p>
	 * <b>Output:</b> The owner of the contract if the logged-in user is allowed to discover it,
	 * otherwise <code>null</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Example 3</b>
	 * </p>
	 *
	 * <pre>all(`myModule:Contract`).filter(c -&gt; $c.get(`owner`) != null).filterSecurity()</pre>
	 *
	 * <p>
	 * <b>Output:</b> The contracts with an owner that the logged-in user is allowed to discover. In
	 * a secured script, <code>all</code> and the reference access already deliver only discoverable
	 * objects, so the trailing <code>filterSecurity</code> is redundant there. Note that discovering
	 * an object does not allow reading its attributes.
	 * </p>
	 *
	 * @param base
	 *        The value to secure: a business object, a collection of business objects or a primitive value.
	 * @return The given value, containing only the business objects that the logged-in user is allowed to
	 *         discover. Type: Same type as the argument.
	 */
	@Label("Filter objects for discoverability")
	@SideEffectFree
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object filterSecurity(@Mandatory Object base, @UsesSecurity boolean withSecurity) {
		return discoverable(base, withSecurity);
	}

}
