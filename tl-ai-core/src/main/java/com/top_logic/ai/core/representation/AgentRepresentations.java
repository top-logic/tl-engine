/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.scripting.HtmlToMarkdown;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.view.HtmlValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * Computes the {@link AgentRepresentation} of an object.
 *
 * <p>
 * The functions of a type are instantiated once and evaluated as the acting user, with the rights and
 * in the language of that user, and without modifications of the knowledge base. An
 * {@link HTMLFragment} result is converted to <i>Markdown</i>.
 * </p>
 *
 * <p>
 * A failure of an expression is logged, and the representation is <code>null</code>, so that the
 * caller falls back to its generic output.
 * </p>
 */
public final class AgentRepresentations {

	/**
	 * Which of the descriptions of an {@link AgentRepresentation} is asked for.
	 */
	public enum Level {

		/** @see AgentRepresentation#getFull() */
		FULL(AgentRepresentation.FULL),

		/** @see AgentRepresentation#getBrief() */
		BRIEF(AgentRepresentation.BRIEF);

		private final String _externalName;

		Level(String externalName) {
			_externalName = externalName;
		}

		/**
		 * The name of the level in TL-Script, the name of the property of the
		 * {@link AgentRepresentation}.
		 */
		public String externalName() {
			return _externalName;
		}

		/**
		 * The level with the given {@link #externalName()}, or <code>null</code> if there is none.
		 */
		public static Level byExternalName(String name) {
			for (Level level : values()) {
				if (level._externalName.equals(name)) {
					return level;
				}
			}
			return null;
		}
	}

	/** The instantiated functions of each type that has a representation. */
	private static final Map<TLClass, Compiled> COMPILED = new ConcurrentHashMap<>();

	private AgentRepresentations() {
		// Static utility.
	}

	/**
	 * The representation that applies to objects of the given type, also one inherited from a
	 * generalization.
	 *
	 * @return The annotation, or <code>null</code> if the type has no representation.
	 */
	public static AgentRepresentation annotation(TLStructuredType type) {
		if (!(type instanceof TLClass)) {
			return null;
		}
		return type.getAnnotation(AgentRepresentation.class);
	}

	/**
	 * Whether objects of the given type have a representation.
	 */
	public static boolean hasRepresentation(TLStructuredType type) {
		return annotation(type) != null;
	}

	/**
	 * The rights of the reader that a representation is computed for on the current thread: the ones of
	 * the run that executes code on this thread, the ones of the current user outside a run.
	 */
	public static ReadFilter currentReader() {
		SecurityContext run = RunSecurityBinding.current();
		ModelSecurity security = run != null ? run.modelSecurity() : ModelSecurity.forAccount(TLContext.currentUser());
		return ReadFilter.forSecurity(security);
	}

	/**
	 * The representation of the given object as <i>Markdown</i>.
	 *
	 * @param reader
	 *        The rights of the reader.
	 * @param obj
	 *        The object to describe.
	 * @param level
	 *        Which description to compute.
	 * @return The <i>Markdown</i> text; <code>null</code> if the type of the object has no such
	 *         description, the reader may not read the object or a value the description reads
	 *         ({@link ReadDenied}), or the description failed.
	 */
	public static String represent(ReadFilter reader, TLObject obj, Level level) {
		if (obj == null || !reader.canRead(obj)) {
			return null;
		}
		TLStructuredType type = obj.tType();
		AgentRepresentation annotation = annotation(type);
		if (annotation == null) {
			return null;
		}
		AgentRepresentation.Description description = compiled((TLClass) type, annotation).get(level);
		if (description == null) {
			return null;
		}
		try {
			// Where the description reads a value the reader must not read: no description, as for an
			// object the reader may not read. No malfunction worth a log entry.
			return ReadDenied.orElse(() -> {
				Object result =
					PersistencyLayer.getKnowledgeBase().withoutModifications(() -> description.describe(obj));
				return toMarkdown(result);
			}, null);
		} catch (RuntimeException ex) {
			Logger.warn("The " + level.externalName() + " " + AgentRepresentation.TAG_NAME + " of type '"
				+ TLModelUtil.qualifiedName(type) + "' failed for object '" + ReadFilter.idOf(obj) + "': "
				+ ex.getMessage(), ex, AgentRepresentations.class);
			return null;
		}
	}

	private static Compiled compiled(TLClass type, AgentRepresentation annotation) {
		Compiled compiled = COMPILED.get(type);
		if (compiled == null || compiled.annotation() != annotation) {
			// A changed model has a changed annotation.
			compiled = Compiled.of(type, annotation);
			COMPILED.put(type, compiled);
		}
		return compiled;
	}

	/**
	 * The result of an expression as <i>Markdown</i>.
	 */
	private static String toMarkdown(Object result) {
		String markdown = markdownOf(result);
		if (markdown == null) {
			return null;
		}
		markdown = markdown.strip();
		return markdown.isEmpty() ? null : markdown;
	}

	private static String markdownOf(Object result) {
		if (result == null) {
			return null;
		}
		if (result instanceof HTMLFragment fragment) {
			return HtmlToMarkdown.convert(HtmlValues.toHtml(fragment));
		}
		if (result instanceof CharSequence text) {
			return text.toString();
		}
		if (result instanceof Collection<?> collection) {
			StringBuilder buffer = new StringBuilder();
			for (Object element : collection) {
				String part = markdownOf(element);
				if (part == null) {
					continue;
				}
				if (buffer.length() > 0) {
					buffer.append('\n');
				}
				buffer.append(part);
			}
			return buffer.toString();
		}
		return SearchExpression.asString(result);
	}

	/**
	 * The instantiated functions of an {@link AgentRepresentation}.
	 *
	 * @param annotation
	 *        The annotation the functions were instantiated from.
	 * @param full
	 *        {@link AgentRepresentation#getFull()}, <code>null</code> if it cannot be instantiated.
	 * @param brief
	 *        {@link AgentRepresentation#getBrief()}, <code>null</code> if there is none or it cannot
	 *        be instantiated.
	 */
	private record Compiled(AgentRepresentation annotation, AgentRepresentation.Description full,
			AgentRepresentation.Description brief) {

		static Compiled of(TLClass type, AgentRepresentation annotation) {
			return new Compiled(annotation,
				compile(type, Level.FULL, annotation.getFull()),
				compile(type, Level.BRIEF, annotation.getBrief()));
		}

		private static AgentRepresentation.Description compile(TLClass type, Level level,
				PolymorphicConfiguration<? extends AgentRepresentation.Description> function) {
			try {
				return TypedConfigUtil.createInstance(function);
			} catch (RuntimeException ex) {
				Logger.warn("The " + level.externalName() + " " + AgentRepresentation.TAG_NAME + " of type '"
					+ TLModelUtil.qualifiedName(type) + "' does not compile: " + ex.getMessage(), ex,
					AgentRepresentations.class);
				return null;
			}
		}

		AgentRepresentation.Description get(Level level) {
			return switch (level) {
				case FULL -> full;
				case BRIEF -> brief;
			};
		}
	}
}
