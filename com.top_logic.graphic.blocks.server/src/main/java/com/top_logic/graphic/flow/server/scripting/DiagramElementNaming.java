/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.scripting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.graphic.flow.callback.DiagramHandler;
import com.top_logic.graphic.flow.data.Diagram;
import com.top_logic.graphic.flow.data.Widget;
import com.top_logic.graphic.flow.server.ui.DescendingBoxVisitor;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelNamingScheme;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectMatcher;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertions;
import com.top_logic.model.TLObject;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ModelNamingScheme} identifying an element in the diagram displayed by a
 * {@link FlowChartComponent} a user can interact with.
 * 
 * <p>
 * An element is identified by its {@link DiagramElementType type}, its
 * {@link Widget#getUserObject() user object} and the name of its handler. If multiple elements have
 * all of these in common, they are exchangeable and the first one in the diagram is used.
 * </p>
 */
public class DiagramElementNaming
		extends ModelNamingScheme<FlowChartComponent, Widget, DiagramElementNaming.Name> {

	/**
	 * {@link ModelName} of a diagram element.
	 */
	public interface Name extends ModelName {

		/** @see #getType() */
		String TYPE = "type";

		/** @see #getHandler() */
		String HANDLER = "handler";

		/** @see #getUserObject() */
		String USER_OBJECT = "user-object";

		/**
		 * The kind of element.
		 */
		@com.top_logic.basic.config.annotation.Name(TYPE)
		@Mandatory
		DiagramElementType getType();

		/** @see #getType() */
		void setType(DiagramElementType value);

		/**
		 * The name of the handler that processes the interaction with the element.
		 * 
		 * <p>
		 * Not set, if the handler has no name.
		 * </p>
		 */
		@com.top_logic.basic.config.annotation.Name(HANDLER)
		@Nullable
		String getHandler();

		/** @see #getHandler() */
		void setHandler(String value);

		/**
		 * The object the element is displayed for.
		 * 
		 * <p>
		 * Not set, if the element is not associated with an object. An object that only exists in
		 * the diagram is described by its type and its attribute values.
		 * </p>
		 */
		@com.top_logic.basic.config.annotation.Name(USER_OBJECT)
		ModelName getUserObject();

		/** @see #getUserObject() */
		void setUserObject(ModelName value);

	}

	/**
	 * Creates a {@link DiagramElementNaming}.
	 */
	public DiagramElementNaming() {
		super(Widget.class, Name.class, FlowChartComponent.class);
	}

	@Override
	protected Maybe<Name> buildName(FlowChartComponent component, Widget element) {
		if (DiagramElementType.of(element) == null) {
			return Maybe.none();
		}
		return Maybe.some(createElementName(component, element));
	}

	@Override
	public Widget locateModel(ActionContext context, FlowChartComponent component, Name name) {
		ElementMatcher matcher = new ElementMatcher(context, name);
		List<Widget> matches = matcher.findIn(component);
		if (matches.isEmpty()) {
			String message = Resources.getInstance().getString(
				I18NConstants.ERROR_ELEMENT_NOT_DISPLAYED__COMPONENT_ELEMENT.fill(component.getName(), name));
			List<Throwable> problems = matcher.getProblems();
			if (problems.isEmpty()) {
				throw ApplicationAssertions.fail(name, message);
			}
			throw ApplicationAssertions.fail(name, message, problems.get(0));
		}
		return matches.get(0);
	}

	/**
	 * Creates the {@link Name} of the given element.
	 * 
	 * @param component
	 *        The component displaying the element.
	 * @param element
	 *        The element to identify, must have a {@link DiagramElementType}.
	 * @return The name that {@link #locateModel(ActionContext, FlowChartComponent, Name) locates} the
	 *         given element, or one that is exchangeable with it.
	 * @throws TopLogicException
	 *         If the element cannot be identified, with the reason.
	 */
	public static Name createElementName(FlowChartComponent component, Widget element) throws TopLogicException {
		DiagramElementType type = DiagramElementType.of(element);
		DiagramHandler handler = type.getHandler(element);
		Object userObject = element.getUserObject();

		Name name = TypedConfiguration.newConfigItem(Name.class);
		name.setType(type);
		String handlerName = handlerName(handler);
		if (handlerName != null) {
			name.setHandler(handlerName);
		}
		if (userObject != null) {
			name.setUserObject(userObjectName(userObject));
		}

		// Ensure that the replay finds the element.
		List<Widget> matches = new ElementMatcher(recordingContext(component), name).findIn(component);
		if (matches.stream().noneMatch(match -> Objects.equals(match.getUserObject(), userObject))) {
			throw new TopLogicException(I18NConstants.ERROR_OBJECT_NOT_IDENTIFIABLE__OBJECT.fill(label(userObject)));
		}
		for (Widget match : matches) {
			Object matchedObject = match.getUserObject();
			if (!Objects.equals(matchedObject, userObject)) {
				throw new TopLogicException(I18NConstants.ERROR_AMBIGUOUS_OBJECT__OBJECT_OTHER
					.fill(label(userObject), label(matchedObject)));
			}
			if (name.getHandler() == null && !handler.equals(type.getHandler(match))) {
				throw new TopLogicException(
					I18NConstants.ERROR_AMBIGUOUS_HANDLER__OBJECT.fill(label(userObject)));
			}
		}
		return name;
	}

	private static ModelName userObjectName(Object userObject) {
		Maybe<? extends ModelName> regularName = ModelResolver.buildModelNameIfAvailable(userObject);
		if (regularName.hasValue()) {
			return regularName.get();
		}
		if (userObject instanceof TLObject tlObject && tlObject.tTransient()) {
			Maybe<? extends ModelName> description = TransientTLObjectNaming.forceBuildName(tlObject);
			if (description.hasValue()) {
				return description.get();
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_OBJECT_WITHOUT_NAME__OBJECT.fill(label(userObject)));
	}

	/**
	 * The configured name of the given handler, <code>null</code> if it has none.
	 */
	private static String handlerName(DiagramHandler handler) {
		if (handler instanceof ConfiguredInstance<?> instance
			&& instance.getConfig() instanceof NamedConfiguration config) {
			return StringServices.nonEmpty(config.getName());
		}
		return null;
	}

	private static String label(Object object) {
		return MetaLabelProvider.INSTANCE.getLabel(object);
	}

	private static ActionContext recordingContext(FlowChartComponent component) {
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext();
		HttpServletRequest request = displayContext.asRequest();
		return new LiveActionContext(request == null ? null : request.getSession(), component.getMainLayout(),
			displayContext);
	}

	/**
	 * Search for the elements identified by a {@link Name}.
	 */
	private static final class ElementMatcher {

		private final Name _name;

		private final Predicate<Object> _userObjectMatcher;

		private List<Throwable> _problems = Collections.emptyList();

		ElementMatcher(ActionContext context, Name name) {
			_name = name;
			_userObjectMatcher = createUserObjectMatcher(context, name.getUserObject());
		}

		private Predicate<Object> createUserObjectMatcher(ActionContext context, ModelName userObject) {
			if (userObject == null) {
				return Objects::isNull;
			}
			if (userObject instanceof TransientTLObjectNaming.Name description) {
				TransientTLObjectMatcher matcher = new TransientTLObjectMatcher(context, description);
				_problems = matcher.getProblems();
				return matcher::matches;
			}
			Object expected;
			try {
				expected = context.resolve(userObject);
			} catch (RuntimeException | AssertionError ex) {
				_problems = List.of(ex);
				return object -> false;
			}
			return object -> object != null && object.equals(expected);
		}

		/**
		 * All matching elements in the order of the diagram.
		 */
		List<Widget> findIn(FlowChartComponent component) {
			Diagram diagram = (Diagram) component.diagramChannel().get();
			if (diagram == null) {
				return Collections.emptyList();
			}
			ElementCollector collector = new ElementCollector();
			diagram.getRoot().visit(collector, null);
			return collector.getElements().stream().filter(element -> _userObjectMatcher.test(element.getUserObject())).toList();
		}

		/**
		 * Reasons why the name could not be evaluated.
		 */
		List<Throwable> getProblems() {
			return _problems;
		}

		/**
		 * Collects all elements with matching type and handler.
		 */
		private final class ElementCollector extends DescendingBoxVisitor<ElementCollector, Void> {

			private final List<Widget> _elements = new ArrayList<>();

			ElementCollector() {
				super();
			}

			/**
			 * The collected elements in the order of the diagram.
			 */
			List<Widget> getElements() {
				return _elements;
			}

			@Override
			protected ElementCollector visitBox(Widget self, Void arg) {
				DiagramHandler handler = _name.getType().getHandler(self);
				if (handler != null
					&& Objects.equals(StringServices.nonEmpty(_name.getHandler()), handlerName(handler))) {
					_elements.add(self);
				}
				return super.visitBox(self, arg);
			}

			@Override
			protected ElementCollector none() {
				return this;
			}

			@Override
			public ElementCollector apply(ElementCollector a, ElementCollector b) {
				return a;
			}
		}
	}

}
