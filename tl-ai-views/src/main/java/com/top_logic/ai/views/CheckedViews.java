/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.form.EmbeddedViewAnnotation;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.TLFormView;
import com.top_logic.layout.view.navigation.DisplayTargetService.ShowConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * The views of the application as they are with the checked texts in place of their files, and which
 * of them show a view.
 */
final class CheckedViews {

	/** The channel of a page standing for an annotation that holds the object of its form. */
	private static final String EDITED = "edited";

	/**
	 * A view built as a page of its own.
	 *
	 * @param resource
	 *        The full path of the view file.
	 * @param element
	 *        The view.
	 * @param complete
	 *        Whether nothing surrounds the view where it is displayed.
	 */
	record Page(String resource, ViewElement element, boolean complete) {
		// A value.
	}

	private final Map<String, String> _texts;

	/** The checked views that can be instantiated. */
	private final Map<String, Page> _checked = new LinkedHashMap<>();

	/**
	 * Creates {@link CheckedViews}.
	 *
	 * @param texts
	 *        Resource path to the checked text; <code>null</code> for a view that is deleted.
	 */
	CheckedViews(Map<String, String> texts) {
		_texts = texts;
	}

	/** Shows the given page wherever its view file is referenced. */
	void use(Page page) {
		_checked.put(page.resource(), page);
	}

	/** The checked views that can be built. */
	Collection<Page> checked() {
		return _checked.values();
	}

	/** Whether the given view has a checked text no view can be instantiated from. */
	boolean isUnusable(String resource) {
		return _texts.get(resource) != null && !_checked.containsKey(resource);
	}

	/**
	 * The view for the given file.
	 *
	 * @return <code>null</code> for a view that is not checked.
	 * @throws ConfigurationException
	 *         If the view is deleted, or its text is not usable.
	 */
	ViewElement view(String resource) throws ConfigurationException {
		if (!_texts.containsKey(resource)) {
			return null;
		}
		Page page = _checked.get(resource);
		if (page == null) {
			throw new ConfigurationException("View file not found: " + resource);
		}
		return page.element();
	}

	/**
	 * The given view as a page of its own.
	 *
	 * @throws ConfigurationException
	 *         If there is no usable view for the file.
	 */
	Page page(String resource) throws ConfigurationException {
		Page checked = _checked.get(resource);
		return checked != null ? checked
			: new Page(resource, ViewLoader.getOrLoadView(resource), ViewCheck.isComplete(config(resource)));
	}

	private ViewElement.Config config(String resource) throws ConfigurationException {
		String text = _texts.get(resource);
		return ViewLoader.parseConfig(new ArrayList<>(
			text == null ? ViewFiles.sources(resource) : ViewFiles.sourcesWith(resource, text)));
	}

	/**
	 * The pages that may show the given view: the views naming it, and for an annotation of the model
	 * or of a view that shows an attribute or the fields of a type with it, a form doing so.
	 */
	List<Page> embedding(String resource) {
		List<Page> result = new ArrayList<>();
		Set<String> selfChannels = new LinkedHashSet<>();
		for (String embedding : ViewFiles.mentioning(ViewFiles.relative(resource), _texts)) {
			if (embedding.equals(resource) || isUnusable(embedding)) {
				continue;
			}
			try {
				collectAnnotations(config(embedding), resource, selfChannels);
				result.add(page(embedding));
			} catch (ConfigurationException | RuntimeException ex) {
				// A defect of that view, not of the one it shows.
				Logger.info("Not checking " + resource + " within " + embedding + ": " + ex.getMessage(),
					CheckedViews.class);
			}
		}
		for (TLClass type : TLModelUtil.getAllGlobalClasses(ModelService.getApplicationModel())) {
			addAnnotation(type.getAnnotation(TLFormView.class), resource, selfChannels);
			for (TLClassPart part : type.getLocalClassParts()) {
				addAnnotation(part.getAnnotation(TLAttributeView.class), resource, selfChannels);
			}
		}
		for (String selfChannel : selfChannels) {
			result.add(inForm(resource, selfChannel));
		}
		return result;
	}

	/**
	 * Whether the given view shows the other one according to its configuration, be it on demand: by a
	 * reference, as a dialog or as a frame of a tile stack.
	 */
	boolean refersTo(String resource, String referenced) throws ConfigurationException {
		boolean[] result = { false };
		new DescendingConfigurationItemVisitor() {
			@Override
			protected void handlePlainProperty(ConfigurationItem item, PropertyDescriptor property) {
				// A <show-view> goes to a view where another one shows it.
				if (!(item instanceof ShowConfig) && item.value(property) instanceof ViewRef view
					&& referenced.equals(view.fullPath())) {
					result[0] = true;
				}
			}

			void visit(ConfigurationItem item) {
				handleProperties(item);
			}
		}.visit(config(resource));
		return result[0];
	}

	private static void collectAnnotations(ViewElement.Config config, String resource, Set<String> selfChannels) {
		new DescendingConfigurationItemVisitor() {
			@Override
			protected void handleProperties(ConfigurationItem item) {
				if (item instanceof EmbeddedViewAnnotation annotation) {
					addAnnotation(annotation, resource, selfChannels);
				}
				super.handleProperties(item);
			}

			@Override
			protected void handlePlainProperty(ConfigurationItem item, PropertyDescriptor property) {
				// Holds no annotation.
			}
		}.handleProperties(config);
	}

	private static void addAnnotation(EmbeddedViewAnnotation annotation, String resource, Set<String> selfChannels) {
		if (annotation != null && annotation.getView() != null && resource.equals(annotation.getView().fullPath())) {
			String selfChannel = annotation.getSelfChannel();
			selfChannels.add(selfChannel == null ? "" : selfChannel);
		}
	}

	/**
	 * A page showing the given view as an {@link EmbeddedViewAnnotation} does: in a form, whose object
	 * the self channel holds.
	 *
	 * @param selfChannel
	 *        The name of the {@link EmbeddedViewAnnotation#getSelfChannel() self channel}, empty for
	 *        none.
	 */
	static Page inForm(String resource, String selfChannel) {
		String binding = selfChannel.isEmpty() ? ""
			: "<bind channel='" + TagUtil.encodeXMLAttribute(selfChannel) + "' to='" + EDITED + "'/>";
		String text = "<view><channels><channel name='" + EDITED + "'/></channels><form input='" + EDITED + "'>"
			+ "<view-ref view='" + TagUtil.encodeXMLAttribute(ViewFiles.relative(resource)) + "'>" + binding
			+ "</view-ref></form></view>";
		try {
			return new Page(resource, ViewLoader.instantiateView(ViewLoader.parseConfig(
				List.of(CharacterContents.newContent(text, CheckedViews.class.getName())))), false);
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("Cannot show " + resource + " in a form.", ex);
		}
	}

}
