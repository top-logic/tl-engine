/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodHandles;
import java.util.List;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.view.HtmlValues;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.util.Resources;

/**
 * {@link UIElement} that displays HTML content via the {@link ReactHtmlControl} ({@code TLHtml}).
 *
 * <p>
 * The content is read from an input channel and kept in sync with it: a new value on the channel
 * replaces what is displayed. The channel may carry the HTML source as text, an
 * {@link HTMLFragment} - what an HTML literal of a script expression evaluates to - or a
 * {@link BinaryData} document of content type {@code text/html}. A value of any other type has no
 * HTML representation, and a message saying so is displayed in its place.
 * </p>
 *
 * <p>
 * Content displayed as part of the page passes the application's HTML safety check first. Content
 * the check rejects - a script, an attribute that carries one - is not displayed; its place is taken
 * by the message the check reports. Content displayed as a document or as a thumbnail is not
 * checked: it is isolated from the page in a frame of its own, in which no script is executed.
 * </p>
 *
 * <p>
 * Content may refer to resources the element serves itself, e.g. the images of a documentation
 * page: an element carrying the key of such a resource in a
 * {@link ReactHtmlControl#RESOURCE_ATTRIBUTE} gets the URL under which the
 * {@link Config#getResource() resource function} delivers it.
 * </p>
 */
@InApp
public class HtmlElement implements UIElement {

	/**
	 * Configuration for {@link HtmlElement}.
	 */
	@TagName("html")
	@TypeIcon("css:bi bi-filetype-html")
	public interface Config extends UIElement.Config, Inputs, ActionScopeDefinition {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getOnLinkAs()}. */
		String LINK_AS = "link-as";

		/** Name of the value the target of the followed link when no other name is given. */
		String DEFAULT_LINK_AS = "link";


		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		/** Configuration name for {@link #getDisplay()}. */
		String DISPLAY = "display";

		/** Configuration name for {@link #getPrint()}. */
		String PRINT = "print";

		/** Configuration name for {@link #getThumbnailWidth()}. */
		String THUMBNAIL_WIDTH = "thumbnail-width";

		/** Configuration name for {@link #getThumbnailHeight()}. */
		String THUMBNAIL_HEIGHT = "thumbnail-height";

		/** Configuration name for {@link #getOnLink()}. */
		String ON_LINK = "on-link";

		/** Configuration name for {@link #getResource()}. */
		String RESOURCE = "resource";

		/** Name of the variable holding the key of the requested resource in {@link #getResource()}. */
		String RESOURCE_KEY = "key";

		@Override
		@ClassDefault(HtmlElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Channel whose value is displayed as HTML.
		 *
		 * <p>
		 * The HTML source as text, a fragment produced by an HTML literal of a script expression,
		 * or a document of content type {@code text/html}. A value of another type is reported in
		 * place of the content.
		 * </p>
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();

		/**
		 * How the content is displayed.
		 */
		@Name(DISPLAY)
		HtmlDisplay getDisplay();

		/**
		 * Whether content displayed as a document is shown with a button that prints it.
		 *
		 * <p>
		 * The button hands the document to the browser's print dialog, which also offers saving it
		 * as a PDF file. A thumbnail is a picture of a document rather than the document itself and
		 * carries no such button, so the setting has no effect there.
		 * </p>
		 */
		@Name(PRINT)
		boolean getPrint();

		/**
		 * The width in CSS pixels a thumbnail lays its content out at.
		 *
		 * <p>
		 * A thumbnail shows the content as the page it is written for and scales that page down to
		 * the space the element is given, so this is the width the content sees rather than the
		 * width it is displayed at. Together with the thumbnail height it decides the proportions
		 * of the preview, which keeps the aspect ratio of the two.
		 * </p>
		 */
		@Name(THUMBNAIL_WIDTH)
		@IntDefault(800)
		int getThumbnailWidth();

		/**
		 * The height in CSS pixels a thumbnail lays its content out at.
		 *
		 * <p>
		 * The default is the height of a portrait page of the thumbnail width, so content written
		 * as a document appears in the proportions of the paper it is meant for. Content taller
		 * than this is cut off at the bottom of the preview, as a page is.
		 * </p>
		 */
		@Name(THUMBNAIL_HEIGHT)
		@IntDefault(1130)
		int getThumbnailHeight();

		/**
		 * The command a click on a link of the content runs that names its target for the
		 * application rather than for the browser.
		 *
		 * <p>
		 * Such a link carries its target in an attribute of its own, e.g. a link to another
		 * article of a documentation. A click on it does not navigate: the command runs with the
		 * target as its input, e.g. to write the object it names to the channel the content is
		 * computed from. The link may in addition name a section of the content it leads to
		 * ({@code #section}), which is scrolled to once that content is displayed. Without a command,
		 * the browser follows such a link as any other. Content displayed as a document or a
		 * thumbnail takes no clicks of the page, so the command has no effect there.
		 * </p>
		 *
		 * <p>
		 * Configured as {@code <on-link class="..." .../>} inside the {@code <html>} element.
		 * </p>
		 *
		 * @implNote The attribute is {@link ReactHtmlControl#LINK_ATTRIBUTE}.
		 */
		@Name(ON_LINK)
		@Nullable
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ViewCommand> getOnLink();

		/**
		 * The name of the argument holding the target of the followed link, the main argument of the
		 * {@link #getOnLink() command}.
		 *
		 * <p>
		 * The command sees it in addition to its own inputs; its scripts refer to it by this name.
		 * </p>
		 */
		@Name(LINK_AS)
		@StringDefault(DEFAULT_LINK_AS)
		String getOnLinkAs();

		/**
		 * TL-Script function delivering a resource the content refers to, e.g. an image of a
		 * documentation page.
		 *
		 * <p>
		 * The content refers to such a resource by an element - an image, a link to a file - that
		 * carries the key of the resource in an attribute of its own instead of a URL. The element
		 * gets the URL of the resource, and when the browser fetches it, the function is evaluated
		 * with the key as the variable {@value #RESOURCE_KEY} and the values of the
		 * {@link #getInputs() inputs} as variables named after their channels, or by their
		 * <code>as</code> names. It returns the content of the resource as a binary value,
		 * nothing for a key it knows no resource of:
		 * </p>
		 *
		 * <pre>
		 * &lt;html input="docHtml" inputs="doc"&gt;
		 *   &lt;resource&gt;docsResource($doc, $key)&lt;/resource&gt;
		 * &lt;/html&gt;
		 * </pre>
		 *
		 * <p>
		 * Without a function, such elements stay without URL.
		 * </p>
		 *
		 * @implNote The attribute is {@link ReactHtmlControl#RESOURCE_ATTRIBUTE}.
		 */
		@Name(RESOURCE)
		@Supplies(RESOURCE_KEY)
		PolymorphicConfiguration<? extends ItemFunction> getResource();

		/**
		 * The {@link #getOnLink() command} runs with the target of the followed link as argument named by
		 * {@link #getOnLinkAs()}.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			if (part != null && part == getOnLink()) {
				return ActionScope.single(getOnLinkAs());
			}
			return outer;
		}
	}

	private final ChannelRef _inputRef;

	private final HtmlDisplay _display;

	private final boolean _print;

	private final String _cssClass;

	private final int _thumbnailWidth;

	private final int _thumbnailHeight;

	/** The command following a link of the content, {@code null} without one. */
	private final ViewCommand _onLink;

	private final String _onLinkAs;

	/** The configuration {@link #_onLink} was instantiated from, {@code null} without one. */
	private final ViewCommand.Config _onLinkConfig;

	private final List<InputRef> _inputs;

	/** The function delivering the resources of the content, {@code null} without one. */
	private final ItemFunction _resource;

	/**
	 * Creates a new {@link HtmlElement} from configuration.
	 */
	@CalledByReflection
	public HtmlElement(InstantiationContext context, Config config) {
		_inputRef = config.getInput();
		_display = config.getDisplay();
		_print = config.getPrint();
		_cssClass = config.getCssClass();
		_thumbnailWidth = config.getThumbnailWidth();
		_thumbnailHeight = config.getThumbnailHeight();
		PolymorphicConfiguration<? extends ViewCommand> onLink = config.getOnLink();
		_onLinkConfig = onLink instanceof ViewCommand.Config linkConfig ? linkConfig : null;
		_onLink = ViewCommands.instantiate(context, onLink, config.getOnLinkAs());
		_onLinkAs = config.getOnLinkAs();
		_inputs = config.getInputs();
		_resource = context.getInstance(config.getResource());
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ReactHtmlControl control = new ReactHtmlControl(context, _display.getExternalName(), _print, _cssClass,
			_thumbnailWidth, _thumbnailHeight);

		if (_resource != null) {
			InputValues inputs = ChannelInputs.values(_inputs, ChannelInputs.resolve(context, _inputs));
			control.setResourceHandler(key -> resource(inputs, key));
		}

		ViewChannel channel = context.resolveChannel(_inputRef);
		display(control, channel.get());

		ChannelListener listener = (sender, oldValue, newValue) -> display(control, newValue);
		Registration registration = channel.addListener(listener);
		control.addCleanupAction(registration::dispose);

		if (_onLink != null && _onLinkConfig != null) {
			ViewCommandModel command = ViewCommandModel.forCommand(context, _onLink, _onLinkConfig, _onLinkAs);
			control.setLinkHandler(link -> command.execute(link));
		}

		return control;
	}

	/**
	 * The resource of the given key, as the {@link Config#getResource() resource function}
	 * delivers it over the current values of the given inputs.
	 */
	private BinaryData resource(InputValues inputs, String key) {
		// A denied read yields no resource, see InputScript.valueOrNone(...).
		Object result = InputScript.valueOrNone(() -> _resource.apply(inputs, key));
		return result instanceof BinaryData data ? data : null;
	}

	/**
	 * Displays the given channel value, or the reason why it is not displayed.
	 */
	private void display(ReactHtmlControl control, Object value) {
		String html;
		try {
			html = HtmlValues.toHtml(value);
		} catch (I18NRuntimeException ex) {
			control.setError(message(ex));
			return;
		}

		if (_display == HtmlDisplay.INLINE) {
			try {
				SafeHTML.getInstance().check(html);
			} catch (I18NException ex) {
				control.setError(message(ex));
				return;
			}
		}

		control.setHtml(html);
	}

	/**
	 * The message reported to the user for the given failure.
	 */
	private static String message(I18NFailure failure) {
		return Resources.getInstance().getString(failure.getErrorKey());
	}

}
