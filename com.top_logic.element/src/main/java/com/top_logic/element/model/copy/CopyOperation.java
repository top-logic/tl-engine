/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.copy;

import java.util.Map;
import java.util.function.Function;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * Operation for performing a (configurable) deep copy of a model object graph.
 * 
 * <p>
 * By default, all composition references are copied alongside the copied object, but the depth and
 * types of the copy is configurable, see {@link #setFilter(CopyFilter)},
 * {@link #setConstructor(CopyConstructor)}, and {@link #setTransient(Boolean)}.
 * </p>
 *
 * <p>
 * A value entered in a form may name an object that is deleted in the meantime. Such an object is
 * neither copied nor referred to by the copy.
 * </p>
 */
public abstract class CopyOperation {

	/**
	 * Creates a nested copy operation that operates on the same object references as the given
	 * outer operation.
	 */
	public static CopyOperation nested(CopyOperation outerOperation) {
		return new NestedOperation(outerOperation);
	}

	/**
	 * Creates an initial (top-level) copy operation to start a fresh copy.
	 */
	public static CopyOperation initial() {
		return new InitialOperation();
	}

	/**
	 * Sets the context (outer object referencing the copied root object).
	 */
	public abstract TLObject setContext(TLObject object, TLReference contextRef);

	/**
	 * Sets a filter that decides which parts of the input object graph should be copied.
	 */
	public abstract CopyOperation setFilter(CopyFilter filter);

	/**
	 * Sets a constructor function that is responsible for creating new instances in the copied
	 * graph.
	 * 
	 * <p>
	 * If the given constructor function returns <code>null</code> for a given object, the default
	 * constructor is invoked. To filter objects that should not be copied, use
	 * {@link #setFilter(CopyFilter)}.
	 * </p>
	 */
	public abstract CopyOperation setConstructor(CopyConstructor constructor);

	/**
	 * Whether to allocate transient objects by default (if no explicit constructor function is
	 * given).
	 */
	public abstract CopyOperation setTransient(Boolean transientCopy);

	/**
	 * Sets the function deciding the object the values of an original are read from.
	 *
	 * <p>
	 * By default, the values of an original are read from the original itself. An original may be
	 * edited in a buffer holding values that are not stored yet, while the objects referring to it,
	 * its container for instance, still hold the original: given a function returning that buffer,
	 * the copy receives the edited values. Whether a value may be read (see
	 * {@link #withSecurity(Boolean)}) is decided on the object it is read from.
	 * </p>
	 *
	 * <p>
	 * The function decides where the values come from, not what is copied: the copy stands for the
	 * original, in the {@link #getCorrespondence() correspondence} and wherever the copied values
	 * refer to the original.
	 * </p>
	 *
	 * @param valueSource
	 *        The function returning the object to read the values of the given original from, the
	 *        original itself where there is no other; {@code null} to read the values from the
	 *        originals.
	 */
	public abstract CopyOperation setValueSource(Function<? super TLObject, ? extends TLObject> valueSource);

	/**
	 * Whether model security must be considered during the copy operation.
	 *
	 * <p>
	 * The copy is meant to be a pure shortcut: with security enabled it behaves like the equivalent
	 * {@code new(type)..set(attr, $orig.get(attr))..} sequence, where each attribute access is
	 * subject to the usual TL-Script security. Concretely, reading a copied (stored) attribute of
	 * the original is subject to a read-access check: attributes the current user must not read
	 * yield the empty value (<code>null</code>, or an empty collection), exactly as {@code get}
	 * would, so the copy cannot be used to escalate read access. Derived attributes are never
	 * copied (they are recomputed on the copy, governed by their own storage-algorithm), so
	 * security has no effect on them.
	 * </p>
	 *
	 * <p>
	 * On the write side, allocating a copy requires the {@code CREATE} permission on the copied
	 * type (like {@code new(type)}): a user who must not create instances of a type cannot obtain
	 * them via a copy. The per-attribute write check (mirroring {@code set}) is not applied -- the
	 * copy populates the user's own, newly created object with values that were already
	 * read-access-checked.
	 * </p>
	 *
	 * <p>
	 * This holds for persisting a transient object (a persistent copy of a transient original), too:
	 * the creation of the persistent object is checked as above, reading the values of the original
	 * is read-access-checked, and no attribute is write-checked. The values of a transient original
	 * are set by the application and by the user through form fields that follow the write rights of
	 * the attribute, see
	 * {@link ModelAccessRights#isAllowedInitial(Person, TLObject, TLStructuredTypePart, BoundCommandGroup)}.
	 * </p>
	 */
	public abstract CopyOperation withSecurity(Boolean useSecurity);

	/**
	 * Whether a persistent copy keeps the defaults computed in the transaction creating it.
	 *
	 * <p>
	 * When set, an attribute whose {@link DefaultProvider} is
	 * {@link DefaultProvider#isComputedInTransaction() computed in the creating transaction} (e.g.
	 * a sequence number) is not copied to a persistent copy: the copy keeps the value its factory
	 * computed when creating it, instead of receiving the value of the original. This is the way to
	 * persist a transient draft, which never receives such defaults. The decision applies in
	 * addition to a {@link #setFilter(CopyFilter) filter}: a filter cannot copy such an attribute
	 * when this option is set. A transient copy never receives such defaults, so it receives the
	 * value of the original also when this option is set.
	 * </p>
	 *
	 * <p>
	 * By default, all attributes are copied.
	 * </p>
	 */
	public abstract CopyOperation skipTransactionDefaults(boolean skip);

	/**
	 * Final step of the copy that ensures that all inner fields of all
	 * {@link #copyReference(TLObject) copied} objects and nested compositions are filled.
	 */
	public abstract void finish();

	/**
	 * A mapping of copies indexed by their originals.
	 */
	public abstract Map<TLObject, TLObject> getCorrespondence();

	/**
	 * Copies the given object (without any inner properties).
	 * 
	 * <p>
	 * To ensure that all inner fields are filled, ensure that {@link #finish()} is called
	 * afterwards.
	 * </p>
	 */
	public abstract Object copyReference(TLObject orig);

	/**
	 * Resolves the copy of an original that has potentially copied before.
	 */
	protected abstract TLObject resolveCopy(TLObject orig);

	/**
	 * Enters a copy to be resolved later on.
	 * 
	 * @see #resolveCopy(TLObject)
	 */
	protected abstract void enterCopy(TLObject orig, TLObject copy);

}