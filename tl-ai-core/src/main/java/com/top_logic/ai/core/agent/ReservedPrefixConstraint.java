/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} that rejects names starting with a prefix reserved for the definitions
 * shipped with TopLogic (see {@link TopLogicAgentDefinitions}).
 *
 * <p>
 * Shipped agents are named with the prefix {@value #AGENT_PREFIX}, shipped skills with the prefix
 * {@value #SKILL_PREFIX}. An application chooses names without the prefix of its kind of definition.
 * </p>
 */
public class ReservedPrefixConstraint extends AbstractConfiguredInstance<ReservedPrefixConstraint.Config<?>>
		implements ConstraintCheck {

	/** Prefix of the names of the agents shipped with TopLogic. */
	public static final String AGENT_PREFIX = "TL_";

	/** Prefix of the names of the skills shipped with TopLogic. */
	public static final String SKILL_PREFIX = "tl-";

	/**
	 * Configuration options for {@link ReservedPrefixConstraint}.
	 */
	public interface Config<I extends ReservedPrefixConstraint> extends PolymorphicConfiguration<I> {

		/**
		 * Configuration name of {@link #getPrefix()}.
		 */
		String PREFIX = "prefix";

		/**
		 * The prefix a name must not start with.
		 */
		@Name(PREFIX)
		@StringDefault(AGENT_PREFIX)
		String getPrefix();

	}

	/**
	 * Creates a {@link ReservedPrefixConstraint} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ReservedPrefixConstraint(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		Object value = object.tValue(attribute);
		String prefix = getConfig().getPrefix();
		if (value instanceof String name && name.startsWith(prefix)) {
			return I18NConstants.RESERVED_PREFIX_ERROR__PREFIX_NAME.fill(prefix, name);
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// Only depends on the annotated attribute's own value — no additional dependencies.
	}
}
