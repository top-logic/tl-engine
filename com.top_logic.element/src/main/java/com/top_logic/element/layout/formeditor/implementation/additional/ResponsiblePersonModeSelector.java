/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.formeditor.implementation.additional;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.TLDynamicVisibility;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.util.Pointer;

/**
 * {@link ModeSelector} for the responsible person of an {@link Person account}
 * ({@link Person#RESPONSIBLE_PERSON_ATTR}).
 *
 * <p>
 * Only an agent account has a responsible person. The field is hidden on an account that is no
 * agent account and has no responsible person, so that a form does not offer a value that the
 * model check refuses. It shows on an agent account, also while the mark is entered in the same
 * edit, and on every account that has a value: an administrator who removes the mark sees the
 * value that he must remove with it. Where the field shows, the rule of
 * {@link AdministrativeAttributeModeSelector} applies: only an administrator changes it.
 * </p>
 *
 * @implNote Used as {@link TLDynamicVisibility} of the attribute. A rule in Java and not in
 *           TL-Script, so that every form of an account has it, also without the module that
 *           adds the contact of an account.
 */
@FrameworkInternal
public class ResponsiblePersonModeSelector implements ModeSelector {

	/**
	 * Configuration of {@link ResponsiblePersonModeSelector}.
	 */
	public interface Config<I extends ResponsiblePersonModeSelector> extends PolymorphicConfiguration<I> {

		@Override
		@ClassDefault(ResponsiblePersonModeSelector.class)
		Class<? extends I> getImplementationClass();
	}

	/**
	 * Creates a {@link ResponsiblePersonModeSelector} from configuration.
	 */
	@CalledByReflection
	public ResponsiblePersonModeSelector(InstantiationContext context, Config<?> config) {
		// No configuration options.
	}

	@Override
	public FormVisibility getMode(TLObject object, TLStructuredTypePart attribute, boolean editMode) {
		if (!isAgentAccount(object) && object.tValue(attribute) == null) {
			return FormVisibility.HIDDEN;
		}
		if (!editMode || AdministrativeAttributeModeSelector.isChangeable(object)) {
			return FormVisibility.DEFAULT;
		}
		return FormVisibility.DISABLED;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, boolean editMode,
			Sink<Pointer> trace, OverlayLookup overlays) {
		TLStructuredTypePart mark = object.tType().getPart(Person.AGENT_ACCOUNT_ATTR);
		if (mark != null) {
			trace.add(Pointer.create(object, mark));
		}
		trace.add(Pointer.create(object, attribute));
	}

	/**
	 * Whether the given account, or the account in a form, is marked as an agent account.
	 */
	private static boolean isAgentAccount(TLObject account) {
		TLStructuredTypePart mark = account.tType().getPart(Person.AGENT_ACCOUNT_ATTR);
		return mark != null && Boolean.TRUE.equals(account.tValue(mark));
	}

}
