/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.List;
import java.util.Set;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.channel.ChannelBindingConfig;
import com.top_logic.layout.view.form.EmbeddedViewAnnotation;
import com.top_logic.layout.view.form.FormObjectBinding;

/**
 * A {@link UIElement} that embeds another view as an isolated component.
 *
 * <p>
 * Each {@code <view-ref>} creates an independent instance of the referenced view with its own
 * {@link ViewContext} and channel namespace. Communication across the boundary is established via
 * explicit {@code <bind>} elements that share the parent's channel instance with the child.
 * </p>
 *
 * <p>
 * The referenced view is loaded lazily at control creation time, not at config parse time. This
 * naturally supports multiple instances and recursive usage.
 * </p>
 *
 * @see #createControl(ViewContext)
 *
 * <p>
 * Example:
 * </p>
 *
 * <pre>
 * &lt;view-ref view="customers/detail.view.xml"&gt;
 *   &lt;bind channel="item" to="selectedCustomer"/&gt;
 * &lt;/view-ref&gt;
 * </pre>
 */
@InApp
public class ReferenceElement implements UIElement {

	/**
	 * Configuration for {@link ReferenceElement}.
	 */
	@TagName("view-ref")
	@TypeIcon("css:bi bi-box-arrow-in-down-right")
	public interface Config extends UIElement.Config, ViewBindings {

		@Override
		@ClassDefault(ReferenceElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getView()}. */
		String VIEW = "view";

		/**
		 * Path to the referenced {@code .view.xml} file, relative to {@code /WEB-INF/views/}.
		 */
		@Name(VIEW)
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getView();

		/** @see #getView() */
		void setView(ViewRef value);
	}

	private final ViewRef _view;

	private final List<ChannelBindingConfig> _bindings;

	private final String _cssClass;

	/**
	 * The channel of the referenced view holding the object of the form the view is embedded in,
	 * {@code null} for none.
	 */
	private final String _formObjectChannel;

	/**
	 * Creates a new {@link ReferenceElement} from configuration.
	 */
	@CalledByReflection
	public ReferenceElement(InstantiationContext context, Config config) {
		this(config.getView(), config.getBindings(), config.getCssClass(), null);
	}

	private ReferenceElement(ViewRef view, List<ChannelBindingConfig> bindings, String cssClass,
			String formObjectChannel) {
		_view = view;
		_bindings = bindings;
		_cssClass = cssClass;
		_formObjectChannel = formObjectChannel;
	}

	/**
	 * A {@link ReferenceElement} embedding the given view file without bindings.
	 *
	 * @param view
	 *        The view file to embed.
	 */
	public static ReferenceElement of(ViewRef view) {
		return new ReferenceElement(view, List.of(), null, null);
	}

	/**
	 * A {@link ReferenceElement} embedding the view file a model annotation names into a form.
	 *
	 * <p>
	 * The fields of the view edit the object of the form the element is built in. If the annotation
	 * names a {@link EmbeddedViewAnnotation#getSelfChannel() self channel}, that channel of the view
	 * holds the object of the form, see {@link FormObjectBinding}; the view must declare it.
	 * </p>
	 *
	 * @param annotation
	 *        The annotation naming the view.
	 */
	public static ReferenceElement of(EmbeddedViewAnnotation annotation) {
		return new ReferenceElement(annotation.getView(), List.of(), null,
			StringServices.nonEmpty(annotation.getSelfChannel()));
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.view(_view));
	}

	@Override
	public IReactControl createControl(ViewContext parentContext) {
		String fullPath = _view.fullPath();

		ViewElement referencedView;
		try {
			referencedView = ViewBuildObserver.loadView(parentContext, fullPath);
		} catch (ConfigurationException ex) {
			// A defective view replaces only itself: the enclosing application keeps rendering, so its
			// navigation and app bar stay usable and the View Designer can still be opened to repair
			// the view.
			Logger.error("Rendering a placeholder for the view that could not be loaded: " + fullPath, ex,
				ReferenceElement.class);
			return ViewLoadError.createControl(parentContext, fullPath, ex);
		}

		ViewContext childContext = ViewBindings.embeddedContext(parentContext, _bindings);
		Set<String> boundChannels = ViewBindings.boundChannels(_bindings);
		FormObjectBinding formObject = null;
		if (_formObjectChannel != null) {
			boundChannels.add(_formObjectChannel);
			formObject = FormObjectBinding.register(childContext, _formObjectChannel, parentContext.getFormModel());
		}

		// A view that fails while it is built - or does not declare a bound channel - replaces only
		// itself as well.
		ViewUnitControl viewControl = ViewUnitControl.forView(childContext, fullPath, referencedView, boundChannels);
		viewControl.setViewSource(fullPath);
		viewControl.setCssClass(_cssClass);
		if (formObject != null) {
			viewControl.addCleanupAction(formObject::release);
		}
		return viewControl;
	}
}
