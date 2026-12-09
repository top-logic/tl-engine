/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;

/**
 * What this application knows about the identifiers a model passes to a tool.
 *
 * <p>
 * {@link TidDiagnostics} recognises the mistakes that every application sees - a uuid, a printed
 * object, an unknown type, an id of the wrong shape - by itself. The one class it cannot recognise
 * is the identifier an application's own users speak in: an order number, a ticket code, a part
 * number. Which string is such a code, and which tool turns it into an object id, is knowledge only
 * the application has, so it declares it here.
 * </p>
 *
 * @see ObjectIdSettings
 * @see TidDiagnostics#explain(String, TidDiagnostics.Types)
 */
@TagName("object-ids")
@DisplayOrder({
	ObjectIdConfig.HINTS,
})
public interface ObjectIdConfig extends ConfigPart {

	/** Configuration property name for {@link #getHints()}. */
	String HINTS = "hints";

	/**
	 * What the model is told about a code of this application that it passed to a tool instead of
	 * the id of an object.
	 *
	 * <p>
	 * The hints are tried in the order of the list. The first whose
	 * {@link HintConfig#getPattern() pattern} fits the code decides what the model is told.
	 * </p>
	 *
	 * @implNote Tried before the built-in explanations. The list composes additively across
	 *           configuration files, so an application adds its hints without restating the ones
	 *           another module declared.
	 *
	 * @see #HINTS
	 */
	@Name(HINTS)
	@Label("Hints")
	@EntryTag("hint")
	List<HintConfig> getHints();

	/**
	 * What the model is told about one kind of code of this application.
	 *
	 * <p>
	 * A language model reads the sentence, not a person. Write it as an instruction: what the code
	 * is, and which tool finds the object.
	 * </p>
	 */
	@Label("Hint")
	@DisplayOrder({
		HintConfig.PATTERN,
		HintConfig.EXPLANATION,
	})
	interface HintConfig extends ConfigurationItem {

		/** Configuration property name for {@link #getPattern()}. */
		String PATTERN = "pattern";

		/** Configuration property name for {@link #getExplanation()}. */
		String EXPLANATION = "explanation";

		/**
		 * The codes this hint is for, as a regular expression.
		 *
		 * <p>
		 * The expression must fit the whole code: {@code ORDER-[0-9]+} fits {@code ORDER-014}, but
		 * no text that only contains such a code. An expression with a mistake fits nothing, and
		 * the log reports it once.
		 * </p>
		 *
		 * @see #PATTERN
		 */
		@Name(PATTERN)
		@Label("Pattern")
		@Mandatory
		String getPattern();

		/**
		 * What the model is told: the rest of a sentence that starts with the code.
		 *
		 * <p>
		 * The sentence starts with the code in quotation marks, and this text continues it.
		 * Example: the text "is an order number. Search for it with the tool
		 * {@code my-module.searchOrders} and use the id from the answer." gives the model a sentence
		 * that starts with: "ORDER-014" is an order number.
		 * </p>
		 *
		 * @see #EXPLANATION
		 */
		@Name(EXPLANATION)
		@Label("Explanation")
		@Mandatory
		String getExplanation();
	}
}
