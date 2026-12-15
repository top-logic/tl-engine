/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * How an object of the annotated type looks to a language model.
 *
 * <p>
 * Each property is a function that takes the object and returns its description, either as a
 * string, which is taken as <i>Markdown</i>, or as an {@link HTMLFragment}, e.g. an HTML literal
 * with a table or a list, which is converted to <i>Markdown</i>, see
 * {@link Description}. A value inserted into an HTML
 * literal is escaped automatically. A reference to another object is written with
 * {@link AgentRepresentationFunctions#ref(com.top_logic.model.TLObject)}, so that the agent can
 * continue with its identifier.
 * </p>
 *
 * <pre>
 * &lt;class name="Event"&gt;
 *     &lt;annotations&gt;
 *         &lt;agent-representation&gt;
 *             &lt;full&gt;&lt;![CDATA[event -&gt; ...]]&gt;&lt;/full&gt;
 *             &lt;brief&gt;&lt;![CDATA[event -&gt; $event + ": " + $event.get(`my.module:Event#start`)]]&gt;&lt;/brief&gt;
 *         &lt;/agent-representation&gt;
 *     &lt;/annotations&gt;
 * &lt;/class&gt;
 * </pre>
 *
 * <p>
 * The annotation is inherited by the specializations of the annotated type; a specialization can
 * annotate a representation of its own.
 * </p>
 *
 * @see AgentRepresentations
 */
@TagName(AgentRepresentation.TAG_NAME)
@TargetType(value = { TLTypeKind.REF, TLTypeKind.COMPOSITION })
@InApp
public interface AgentRepresentation extends TLTypeAnnotation {

	/** The tag of the annotation in a model file. */
	String TAG_NAME = "agent-representation";

	/** @see #getFull() */
	String FULL = "full";

	/** @see #getBrief() */
	String BRIEF = "brief";

	/**
	 * The complete description of a single object.
	 *
	 * <p>
	 * A function taking the object and returning a <i>Markdown</i> string or an HTML fragment.
	 * </p>
	 */
	@Name(FULL)
	@Mandatory
	PolymorphicConfiguration<? extends Description> getFull();

	/**
	 * A description of an object in a single line, shown in lists.
	 *
	 * <p>
	 * A function taking the object and returning a <i>Markdown</i> string or an HTML fragment. Without
	 * it, a list shows the label of the object.
	 * </p>
	 */
	@Name(BRIEF)
	PolymorphicConfiguration<? extends Description> getBrief();

	/**
	 * A description of an object for a language model.
	 *
	 * @see AgentRepresentation#getFull()
	 * @see AgentRepresentation#getBrief()
	 */
	interface Description {

		/**
		 * Describes the given object.
		 *
		 * <p>
		 * Computed as the acting user, without modifications of the knowledge base.
		 * </p>
		 *
		 * @param object
		 *        The object to describe.
		 * @return The description: a <i>Markdown</i> string, an {@link HTMLFragment}, which is
		 *         converted to <i>Markdown</i>, or a list of those, whose descriptions are given one
		 *         per line. Nothing or an empty text gives no description.
		 */
		Object describe(TLObject object);

	}

}
