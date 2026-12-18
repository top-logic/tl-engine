/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.html;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.basic.xml.TagWriter.State;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.Renderer;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.mig.html.Media;
import com.top_logic.mig.html.layout.tag.JSPErrorUtil;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.tool.export.pdf.PDFRenderer;

/**
 * Base class for {@link SearchExpression}s that produce page output as side-effect to their
 * {@link #evalWith(EvalContext, Args) evaluation}.
 * 
 * <p>
 * When no page output could be generated then a {@link HTMLFragment} is returned that generates the
 * page output.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class RenderExpression extends SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		DisplayContext context = definitions.getDisplayContext();
		TagWriter out = definitions.getOut();

		if (out == null) {
			EvalContext originalContext = definitions.snapshot();
			return new HTMLFragment() {
				@Override
				public void write(DisplayContext context2, TagWriter out2) throws IOException {
					internalWrite(context2, out2, args, originalContext);
				}
			};
		}

		internalWrite(context, out, args, definitions);

		return null;
	}

	void internalWrite(DisplayContext context, TagWriter out, Args args, EvalContext definitions) {
		int tagDepth = out.getDepth();
		try {
			write(context, out, args, definitions);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		} catch (ReadDenied ex) {
			// Last resort, if a part did not handle the signal itself: show the placeholder instead
			// of the rest of the contents and close the elements opened so far.
			try {
				writeReadDeniedRest(out, tagDepth);
			} catch (IOException inner) {
				throw new UncheckedIOException(inner);
			}
		} catch (Throwable ex) {
			if (definitions.isCancelled()) {
				// The cancellation ends the evaluation, it is no failure to render.
				throw ex;
			}
			try {
				JSPErrorUtil.produceErrorOutput(context, out, "Rendering dynamic contents failed.", ex,
					HtmlMacro.class);
				out.endAll(tagDepth);
			} catch (Throwable inner) {
				ex.addSuppressed(inner);
				throw ex;
			}
		}
	}

	/**
	 * Writes the macro contents as side-effect of {@link #evalWith(EvalContext, Args)}.
	 */
	protected abstract void write(DisplayContext context, TagWriter out, Args args, EvalContext definitions)
			throws IOException;

	/**
	 * Writes the output for a part of the contents that reads a value the user must not read
	 * ({@link ReadDenied}).
	 * 
	 * <p>
	 * The {@link MaskedValues#placeholder()} is written as text, also into an attribute value. In a
	 * CSS class attribute, nothing is written, since a class cannot show the placeholder.
	 * </p>
	 */
	protected static void writeReadDenied(TagWriter out) {
		State state = out.getState();
		if (state == State.CLASS_ATTRIBUTE_START || state == State.CLASS_ATTRIBUTE) {
			return;
		}
		out.writeText(MaskedValues.placeholder());
	}

	/**
	 * Completes the output of a rendering that was aborted because it reads a value the user must
	 * not read ({@link ReadDenied}).
	 *
	 * <p>
	 * The output for the denied part (see {@link #writeReadDenied(TagWriter)}) is written instead
	 * of the rest of the contents, and the elements opened since the rendering started are closed.
	 * </p>
	 *
	 * @param out
	 *        The writer the aborted rendering wrote to.
	 * @param tagDepth
	 *        The {@link TagWriter#getDepth() depth} of the writer before the rendering started.
	 */
	public static void writeReadDeniedRest(TagWriter out, int tagDepth) throws IOException {
		writeReadDenied(out);
		out.endAll(tagDepth);
	}

	/**
	 * Utility to write the given value to the page.
	 */
	protected static void writeValue(DisplayContext context, TagWriter out, Renderer<Object> renderer, Object value)
			throws IOException {
		if (value == null) {
			// Skip.
			return;
		}

		if (value instanceof Collection<?>) {
			for (Object entry : (Collection<?>) value) {
				writeValue(context, out, renderer, entry);
			}
		} else if (value instanceof HTMLFragment) {
			((HTMLFragment) value).write(context, out);
		} else if (value instanceof Number num) {
			// No internationalized formatting for numbers. Otherwise it is almost impossible to
			// compute values for technical attributes like width and height. If formatting is
			// required, this can be done explicitly.
			if (value instanceof Long x) {
				out.writeText(x.toString());
			} else if (value instanceof Integer x) {
				out.writeInt(x.intValue());
			} else {
				double x = num.doubleValue();
				if (Math.round(x) == x && x >= Long.MIN_VALUE && x <= Long.MAX_VALUE) {
					// Do not output .0 when the number was de-facto an integer (TL-Script only
					// operates on doubles).
					out.writeText(Long.toString(num.longValue()));
				} else {
					out.writeText(num.toString());
				}
			}
		} else if (value instanceof CharSequence text) {
			// Short-cut for common case.
			out.writeText(text);
		} else {
			Media media = context.getOutputMedia();
			if (media == Media.PDF) {
				PDFRenderer pdfRenderer = LabelProviderService.getInstance().getPDFRenderer(value);
				if (pdfRenderer != null) {
					pdfRenderer.write(context, out, null, value);
					return;
				}
			}
			Renderer<? super Object> valueRenderer = LabelProviderService.getInstance().getRenderer(value);
			if (valueRenderer == null) {
				valueRenderer = renderer;
			}

			valueRenderer.write(context, out, value);
		}
	}

}
