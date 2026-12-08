/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.presentation.document;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.jsoup.nodes.Entities;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.search.document.FileView;
import com.top_logic.presentation.script.PptRenderFunctions;

/**
 * {@link FileView} of a PowerPoint presentation: the pictures of its slides, one below the other.
 */
public class PptxFileView extends AbstractConfiguredInstance<PptxFileView.Config<?>> implements FileView {

	/**
	 * Configuration of a {@link PptxFileView}.
	 */
	public interface Config<I extends PptxFileView> extends FileView.Config<I> {

		@Override
		@ClassDefault(PptxFileView.class)
		Class<? extends I> getImplementationClass();
	}

	/** The width in pixels of the slide pictures. */
	static final int PICTURE_WIDTH = 960;

	/** The style of the view: the slides one below the other. */
	private static final String VIEW_STYLE = "body{margin:0;padding:12px;background:#e9e9e9}"
		+ "img{display:block;width:100%;height:auto;margin:0 0 12px;background:#fff;"
		+ "box-shadow:0 1px 3px rgba(0,0,0,.3)}";

	/**
	 * Creates a {@link PptxFileView} from configuration.
	 */
	public PptxFileView(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public String view(String name, BinaryData file) {
		List<BinaryData> pictures = PptRenderFunctions.render(file, null, PICTURE_WIDTH);
		StringBuilder html = new StringBuilder();
		html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>")
			.append(Entities.escape(name)).append("</title><style>").append(VIEW_STYLE)
			.append("</style></head><body>");
		for (int n = 0; n < pictures.size(); n++) {
			html.append("<img alt=\"").append(n + 1).append("\" src=\"data:image/png;base64,")
				.append(Base64.getEncoder().encodeToString(bytes(pictures.get(n)))).append("\">");
		}
		html.append("</body></html>");
		return html.toString();
	}

	/**
	 * The number of slides and the title of each.
	 */
	@Override
	public String describe(BinaryData file) {
		List<String> titles = slideTitles(file);
		if (titles == null) {
			return null;
		}
		StringBuilder result = new StringBuilder().append(titles.size())
			.append(titles.size() == 1 ? " slide:" : " slides:");
		for (int n = 0; n < titles.size(); n++) {
			result.append(n == 0 ? " " : "; ").append(n + 1).append(' ').append(titles.get(n));
		}
		return result.append('.').toString();
	}

	/**
	 * The titles of the slides of a presentation, <code>null</code> when it cannot be read.
	 */
	private static List<String> slideTitles(BinaryData file) {
		try (InputStream in = file.getStream(); XMLSlideShow show = new XMLSlideShow(in)) {
			List<String> titles = new ArrayList<>();
			for (XSLFSlide slide : show.getSlides()) {
				String title = title(slide);
				titles.add(title == null || title.isBlank() ? "(no title)" : title.strip().replaceAll("\\s+", " "));
			}
			return titles;
		} catch (IOException | RuntimeException ex) {
			Logger.info("Cannot read the slide titles of " + file.getName() + ": " + ex.getMessage(), ex,
				PptxFileView.class);
			return null;
		}
	}

	/**
	 * The title of a slide: the text of its title placeholder, also of the centered one of a title
	 * slide; <code>null</code> when it has none.
	 */
	private static String title(XSLFSlide slide) {
		String title = slide.getTitle();
		if (title != null) {
			return title;
		}
		for (XSLFShape shape : slide.getShapes()) {
			if (shape instanceof XSLFTextShape text && text.getPlaceholder() == Placeholder.CENTERED_TITLE) {
				return text.getText();
			}
		}
		return null;
	}

	private static byte[] bytes(BinaryData data) {
		try (InputStream in = data.getStream()) {
			return in.readAllBytes();
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
