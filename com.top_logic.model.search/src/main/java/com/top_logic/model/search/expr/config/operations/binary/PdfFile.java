/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URL;
import java.net.URLConnection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.xhtmlrenderer.css.sheet.StylesheetInfo;
import org.xhtmlrenderer.layout.SharedContext;
import org.xhtmlrenderer.pdf.ITextFontResolver;
import org.xhtmlrenderer.pdf.ITextOutputDevice;
import org.xhtmlrenderer.pdf.ITextRenderer;
import org.xhtmlrenderer.pdf.ITextUserAgent;
import org.xhtmlrenderer.render.FSFont;
import org.xhtmlrenderer.render.JustificationInfo;
import org.xhtmlrenderer.simple.extend.XhtmlNamespaceHandler;

import com.lowagie.text.DocumentException;
import com.lowagie.text.pdf.BaseFont;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.shared.html.TagUtilShared;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DummyControlScope;
import com.top_logic.layout.Renderer;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.mig.html.Media;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.export.pdf.PDFRenderer;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link GenericMethod} implementation that generates a PDF from HTML content.
 *
 * <p>
 * This function converts HTML content (given as String, HTML literal, or binary data) into PDF
 * binary data. The HTML given must be well-formed XHTML for proper PDF generation.
 * </p>
 *
 * <p>
 * Usage examples:
 * </p>
 *
 * <pre>
 * // String literal with default filename "document.pdf"
 * pdfFile("""
 *   &lt;html&gt;
 *     &lt;body&gt;
 *       &lt;h1&gt;My PDF Document&lt;/h1&gt;
 *       &lt;p&gt;This is generated from HTML.&lt;/p&gt;
 *     &lt;/body&gt;
 *   &lt;/html&gt;
 * """)
 *
 * // HTMLFragment literal with custom filename
 * pdfFile({{{
 *   &lt;html&gt;
 *     &lt;body&gt;
 *       &lt;h1&gt;Invoice&lt;/h1&gt;
 *       &lt;p&gt;Amount: ${$invoice.get('amount')}&lt;/p&gt;
 *     &lt;/body&gt;
 *   &lt;/html&gt;
 * }}}, "invoice-2024-001")
 * </pre>
 *
 * <p>
 * The built-in fonts of a PDF know only the characters of the Windows code page 1252; any other
 * character (a minus sign, an arrow) is left out. For such text, the style of the HTML names the
 * font family {@value #UNICODE_FONT_FAMILY}, which is embedded into the PDF. A page that does not
 * name it is rendered with the built-in fonts as before.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class PdfFile extends GenericMethod {

	/**
	 * Conversion factor from DPI to points (72 points per inch).
	 */
	private static final float DPI_TO_POINTS_FACTOR = 72f;

	/**
	 * Number of anti-aliasing passes for better rendering quality.
	 */
	private static final int ANTI_ALIASING_PASSES = 1;

	/**
	 * Default page width in pixels at 150 DPI (A4 width: 210mm approximately 1240px).
	 */
	private static final int DEFAULT_PAGE_WIDTH = 1240;

	/**
	 * Default page height in pixels at 150 DPI (A4 height: 297mm approximately 1754px).
	 */
	private static final int DEFAULT_PAGE_HEIGHT = 1754;

	/**
	 * Default margin in millimeters.
	 */
	private static final int DEFAULT_MARGIN_MM = 15;

	/**
	 * Conversion factor from millimeters to inches.
	 */
	private static final float INCH_MILLIES_FACTOR = 25.4F;

	/**
	 * Font family of the embedded font that knows the characters beyond the built-in fonts.
	 *
	 * <p>
	 * A page uses it when its style names it, e.g. {@code body {font-family: Inter}}.
	 * </p>
	 */
	public static final String UNICODE_FONT_FAMILY = "Inter";

	/**
	 * The files of {@link #UNICODE_FONT_FAMILY}, shipped by the module {@code ext-com-inter-fonts}.
	 *
	 * <p>
	 * There is no italic file; the renderer slants the regular one. The bold file is semi-bold
	 * (weight 600); for {@code font-weight: bold} (700) the renderer draws it thicker, so a page
	 * that wants the face as designed writes weight 600.
	 * </p>
	 */
	private static final List<String> UNICODE_FONT_FILES =
		List.of("/themes/core/fonts/Inter-Regular.ttf", "/themes/core/fonts/Inter-SemiBold.ttf");

	private static final Pattern DIMENSION_PATTERN =
		Pattern.compile("(" + "(?:" + "\\d+" + "(?:" + "\\.\\d+" + ")?)" + "|" + "(?:" + "\\.\\d+" + ")" + ")(.*)");

	/**
	 * Standard paper sizes with dimensions in millimeters.
	 */
	public enum PageSize {
		/** A0 paper size (841 x 1189 mm) */
		A0(841, 1189),

		/** A1 paper size (594 x 841 mm) */
		A1(594, 841),

		/** A2 paper size (420 x 594 mm) */
		A2(420, 594),

		/** A3 paper size (297 x 420 mm) */
		A3(297, 420),

		/** A4 paper size (210 x 297 mm) - most common */
		A4(210, 297),

		/** A5 paper size (148 x 210 mm) */
		A5(148, 210),

		/** A6 paper size (105 x 148 mm) */
		A6(105, 148),

		/** US Letter (216 x 279 mm / 8.5 x 11 inches) */
		LETTER(216, 279),

		/** US Legal (216 x 356 mm / 8.5 x 14 inches) */
		LEGAL(216, 356),

		/** US Tabloid (279 x 432 mm / 11 x 17 inches) */
		TABLOID(279, 432);

		private final int _widthMm;
		private final int _heightMm;

		PageSize(int widthMm, int heightMm) {
			_widthMm = widthMm;
			_heightMm = heightMm;
		}

		/**
		 * Get the width in pixels for the given resolution.
		 *
		 * @param resolution
		 *        The resolution in DPI
		 * @return The width in pixels
		 */
		public int getWidth(float resolution) {
			return toPixel(_widthMm, resolution);
		}

		/**
		 * Get the height in pixels for the given resolution.
		 *
		 * @param resolution
		 *        The resolution in DPI
		 * @return The height in pixels
		 */
		public int getHeight(float resolution) {
			return toPixel(_heightMm, resolution);
		}
	}

	/**
	 * Creates a {@link PdfFile} expression.
	 */
	protected PdfFile(String name, SearchExpression[] arguments) {
		super(name, arguments);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new PdfFile(getName(), arguments);
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return TLModelUtil.findType(TypeSpec.BINARY_TYPE);
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		// Extract the HTML content from the first argument (can be String or HTMLFragment)
		Object htmlArg = asSingleElement(arguments[0]);

		// Return null if no HTML content provided
		if (htmlArg == null) {
			return null;
		}

		String filename = asString(arguments[1]);

		// Extract optional rendering parameters
		PageSize pageSize = asPageSize(arguments[2]);
		boolean landscape = asBoolean(arguments[3]);
		Object pageWidthAdjust = arguments[4];
		Object pageHeightAdjust = arguments[5];
		Object defaultMarginVal = arguments[6];
		Object marginLeftVal = arguments[7];
		Object marginRightVal = arguments[8];
		Object marginTopVal = arguments[9];
		Object marginBottomVal = arguments[10];
		float resolution = asFloat(arguments[11]);
		boolean offline = asBoolean(arguments[12]);

		// Determine page dimensions: start with pageSize if given, then apply adjustments
		double pageWidth;
		double pageHeight;
		if (pageSize != null) {
			pageWidth = pageSize.getWidth(resolution);
			pageHeight = pageSize.getHeight(resolution);
		} else {
			pageWidth = DEFAULT_PAGE_WIDTH;
			pageHeight = DEFAULT_PAGE_HEIGHT;
		}

		// Apply adjustments if provided
		if (pageWidthAdjust != null) {
			pageWidth = toPixel(pageWidthAdjust, resolution, pageWidth, pageWidth);
		}
		if (pageHeightAdjust != null) {
			pageHeight = toPixel(pageHeightAdjust, resolution, pageHeight, pageHeight);
		}

		if (landscape) {
			// Swap width and height for landscape
			double tmp = pageWidth;
			pageWidth = pageHeight;
			pageHeight = tmp;
		}

		double defaultMargin = toPixel(defaultMarginVal, resolution, 0.0, pageWidth);
		double marginLeft = toPixel(marginLeftVal, resolution, defaultMargin, pageWidth);
		double marginRight = toPixel(marginRightVal, resolution, defaultMargin, pageWidth);
		double marginTop = toPixel(marginTopVal, resolution, defaultMargin, pageHeight);
		double marginBottom = toPixel(marginBottomVal, resolution, defaultMargin, pageHeight);

		// Calculate content area dimensions (page minus margins)
		double contentWidth = pageWidth - marginLeft - marginRight;
		double contentHeight = pageHeight - marginTop - marginBottom;

		// Convert to HTML string (SVG needs content area dimensions for img tag sizing)
		String html;
		try {
			html = toHtmlString(htmlArg, contentWidth, contentHeight);
		} catch (IOException ex) {
			throw new TopLogicException(I18NConstants.ERROR_HTML_RENDER_FAILED__MSG
				.fill(ExceptionUtil.reasonKey(ex)), ex);
		}

		// Return null if HTML is empty after conversion
		if (html == null || html.trim().isEmpty()) {
			return null;
		}

		// Ensure the filename has .pdf extension
		if (!filename.toLowerCase().endsWith(".pdf")) {
			filename = filename + ".pdf";
		}

		try {
			// Convert HTML to PDF with specified parameters and return as binary data
			byte[] pdfBytes = convertHtmlToPdf(html, pageWidth, pageHeight, resolution,
				marginLeft, marginRight, marginTop, marginBottom, offline);

			// Wrap as BinaryData with appropriate content type and filename
			return BinaryDataFactory.createBinaryData(pdfBytes, "application/pdf", filename);

		} catch (DocumentException | IOException ex) {
			// Log error and return null on conversion failure
			throw new TopLogicException(I18NConstants.ERROR_PDF_GENERATION_FAILED__MSG
				.fill(ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	private double toPixel(Object size, float dpi, double defaultValue, double full) {
		if (size == null) {
			return defaultValue;
		}
		if (size instanceof Number num) {
			return num.doubleValue();
		}

		String sizeSpec = size.toString();
		Matcher matcher = DIMENSION_PATTERN.matcher(sizeSpec);
		if (!matcher.matches()) {
			throw new TopLogicException(I18NConstants.INVALID_SIZE_FORMAT__VALUE.fill(sizeSpec));
		}

		double value = Double.parseDouble(matcher.group(1));
		String unit = matcher.group(2).trim().toLowerCase();

		switch (unit) {
			case "":
			case "px":
				return value;

			case "mm":
				return (value / 10) / 2.54 * dpi;
			case "cm":
				return value / 2.54 * dpi;
			case "in":
				return value * dpi;
			case "%":
				return value / 100 * full;
			default:
				throw new TopLogicException(I18NConstants.INVALID_SIZE_FORMAT__VALUE.fill(sizeSpec));
		}
	}

	/**
	 * Computes the number of pixels from the resolution (DPI) and the number of millimeters.
	 */
	private static int toPixel(int millimeter, float resolution) {
		return (int) (millimeter * (resolution / INCH_MILLIES_FACTOR));
	}

	/**
	 * Converts an argument to a {@link PageSize} enum value.
	 *
	 * @param arg
	 *        The argument (can be String, PageSize, or null)
	 * @return The PageSize enum value, or null if not provided
	 */
	private PageSize asPageSize(Object arg) {
		if (arg == null) {
			return null;
		}
		if (arg instanceof PageSize) {
			return (PageSize) arg;
		}
		if (arg instanceof String) {
			String str = (String) arg;
			if (str.isEmpty()) {
				return null;
			}
			try {
				return PageSize.valueOf(str.toUpperCase());
			} catch (IllegalArgumentException e) {
				String validValues = String.join(", ", java.util.Arrays.stream(PageSize.values())
					.map(Enum::name)
					.toArray(String[]::new));
				throw new TopLogicException(I18NConstants.ERROR_INVALID_PAGE_SIZE__VALUE_VALID.fill(str, validValues));
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_INVALID_PAGE_SIZE__VALUE_VALID.fill(
			arg.getClass().getName(), "String or PageSize"));
	}

	/**
	 * Converts the input argument to an HTML string.
	 *
	 * @param htmlArg
	 *        Either a string, an HTML literal or binary data.
	 * @param contentWidth
	 *        The content area width in pixels (page width minus left and right margins).
	 * @param contentHeight
	 *        The content area height in pixels (page height minus top and bottom margins).
	 * @return The HTML content as a string.
	 * @throws IOException
	 *         If reading input or rendering fails.
	 */
	private String toHtmlString(Object htmlArg, double contentWidth, double contentHeight) throws IOException {
		if (htmlArg instanceof String) {
			// Direct string input
			return (String) htmlArg;
		} else if (htmlArg instanceof HTMLFragment) {
			// Render HTMLFragment to string
			return renderFragmentToString((HTMLFragment) htmlArg);
		} else if (htmlArg instanceof BinaryDataSource) {
			// Read HTML from BinaryDataSource (check content type)
			BinaryDataSource binaryData = (BinaryDataSource) htmlArg;
			String contentType = binaryData.getContentType();

			if (contentType != null && contentType.startsWith("text/html")) {
				// HTML content can be used directly
				return StreamUtilities.readAllFromStream(binaryData);
			} else if (contentType != null && contentType.startsWith("text/plain")) {
				// Plain text needs to be wrapped in proper HTML structure
				String plainText = StreamUtilities.readAllFromStream(binaryData);
				return "<html><body><pre>" + TagUtilShared.encodeXML(plainText) + "</pre></body></html>";
			} else if (contentType != null && contentType.startsWith("image/svg")) {
				// SVG content needs to be embedded in HTML as an img tag with data URI
				String svgContent = StreamUtilities.readAllFromStream(binaryData);
				String base64Svg = java.util.Base64.getEncoder().encodeToString(svgContent.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				String dataUri = "data:image/svg+xml;base64," + base64Svg;

				// Use content area dimensions for the image
				return "<html><body><img src=\"" + dataUri + "\" width=\"" + contentWidth
					+ "\" height=\"" + contentHeight + "\" style=\"display:block;\"/></body></html>";
			} else {
				throw new TopLogicException(I18NConstants.ERROR_INVALID_BINARY_CONTENT_TYPE__TYPE.fill(contentType));
			}
		} else {
			// Use registered renderer for unknown types (e.g., StructuredText)
			return renderWithLabelProvider(htmlArg);
		}
	}

	/**
	 * Renders an object using the registered {@link Renderer} from {@link LabelProviderService}.
	 *
	 * <p>
	 * This is how a value of a type the engine does not know here - the HTML text of an HTML
	 * attribute, say - becomes HTML source, with its images inlined.
	 * </p>
	 *
	 * @param value
	 *        The value to render.
	 * @return The rendered HTML as a string.
	 * @throws IOException
	 *         If rendering fails.
	 */
	public static String renderWithLabelProvider(Object value) throws IOException {
		StringWriter htmlBuffer = new StringWriter();
		DisplayContext context = createDisplayContext();

		PDFRenderer renderer = LabelProviderService.getInstance().getPDFRenderer(value);

		try (TagWriter tagWriter = new TagWriter(htmlBuffer)) {
			renderer.write(context, tagWriter, null, value);
		}

		return htmlBuffer.toString();
	}

	/**
	 * Renders an {@link HTMLFragment} to a string.
	 *
	 * @param fragment
	 *        The fragment to render.
	 * @return The rendered HTML as a string.
	 * @throws IOException
	 *         If rendering fails.
	 */
	private static String renderFragmentToString(HTMLFragment fragment) throws IOException {
		StringWriter htmlBuffer = new StringWriter();
		DisplayContext context = createDisplayContext();

		try (TagWriter tagWriter = new TagWriter(htmlBuffer)) {
			fragment.write(context, tagWriter);
		}

		return htmlBuffer.toString();
	}

	/**
	 * Creates a display context for rendering HTMLFragment.
	 */
	private static DisplayContext createDisplayContext() {
		// Note: Must set up a separate display context to allow rendering of fragments.
		// The "current" display context is not available for control rendering,
		// since the current session is not in rendering mode.
		DisplayContext context = new DummyDisplayContext(
			ServletContextService.getInstance().getServletContext())
				.initOutputMedia(Media.PDF)
				.initContextPath(
					ServletContextService.getInstance().getServletContext().getContextPath());
		context.initScope(new DummyControlScope());
		context.installSubSessionContext(TLContext.getContext());
		return context;
	}

	/**
	 * Converts HTML string to PDF bytes using Flying Saucer (ITextRenderer).
	 *
	 * @param html
	 *        The HTML content to convert to PDF. Must be well-formed XHTML.
	 * @param pageWidth
	 *        The page width in pixels.
	 * @param pageHeight
	 *        The page height in pixels.
	 * @param resolution
	 *        The resolution in DPI.
	 * @param marginLeft
	 *        The left margin in pixels.
	 * @param marginRight
	 *        The right margin in pixels.
	 * @param marginTop
	 *        The top margin in pixels.
	 * @param marginBottom
	 *        The bottom margin in pixels.
	 * @param offline
	 *        Whether the renderer must not fetch anything the content refers to by a URL; only
	 *        resources embedded as {@code data:} URLs are rendered.
	 * @return The PDF content as byte array.
	 * @throws DocumentException
	 *         If PDF generation fails.
	 * @throws IOException
	 *         If I/O operations fail.
	 */
	private byte[] convertHtmlToPdf(String html, double pageWidth, double pageHeight, float resolution,
			double marginLeft, double marginRight, double marginTop, double marginBottom, boolean offline)
			throws DocumentException, IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();

		try {
			// Create ITextRenderer with resolution conversion factor
			// Factor converts DPI to points: resolution DPI / 72 points per inch
			float resolutionFactor = resolution / DPI_TO_POINTS_FACTOR;
			ITextOutputDevice device = new VisibleTextOutputDevice(resolutionFactor);
			ITextRenderer renderer;
			if (offline) {
				renderer = new ITextRenderer(resolutionFactor, ANTI_ALIASING_PASSES, device,
					new OfflineUserAgent(device, ANTI_ALIASING_PASSES));
			} else {
				renderer = new ITextRenderer(resolutionFactor, ANTI_ALIASING_PASSES, device);
			}
			addUnicodeFont(renderer.getFontResolver());
			SharedContext sharedContext = renderer.getSharedContext();
			sharedContext.setLineBreakingStrategy(
				new QuoteAwareLineBreakingStrategy(sharedContext.getLineBreakingStrategy()));

			ChainingReplacedElementFactory replacedElementFactory = new ChainingReplacedElementFactory();
			replacedElementFactory.addFactory(new SVGReplacedElementFactory(offline));
			replacedElementFactory.addFactory(renderer.getSharedContext().getReplacedElementFactory());
			
			// Configure SVG support for rendering SVG images in HTML
			renderer.getSharedContext().setReplacedElementFactory(replacedElementFactory);

			// Inject page size and margins into HTML if not already present
			String htmlWithPageStyles = injectPageStyles(html, pageWidth, pageHeight,
				marginLeft, marginRight, marginTop, marginBottom);

			// Set the HTML document from the string
			renderer.setDocumentFromString(htmlWithPageStyles);

			// Layout the document for rendering
			renderer.layout();

			// Create the PDF without closing the output stream
			// (finish=false means don't close the stream)
			renderer.createPDF(out, false);

			// Ensure the stream isn't closed by the renderer
			renderer.getWriter().setCloseStream(false);

			// Finalize the PDF generation
			renderer.finishPDF();

			return out.toByteArray();

		} finally {
			// Ensure output stream is closed
			out.close();
		}
	}

	private static void addUnicodeFont(ITextFontResolver fonts) throws DocumentException, IOException {
		for (String file : UNICODE_FONT_FILES) {
			URL font = FileManager.getInstance().getResourceUrl(file);
			if (font == null) {
				throw new IOException("Missing font file: " + file);
			}
			fonts.addFont(font.toExternalForm(), UNICODE_FONT_FAMILY, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, null);
		}
	}

	/**
	 * Injects CSS @page styles into the HTML to define page size and margins.
	 *
	 * @param html
	 *        The original HTML content.
	 * @param pageWidth
	 *        The page width in pixels.
	 * @param pageHeight
	 *        The page height in pixels.
	 * @param marginLeft
	 *        The left margin in pixels.
	 * @param marginRight
	 *        The right margin in pixels.
	 * @param marginTop
	 *        The top margin in pixels.
	 * @param marginBottom
	 *        The bottom margin in pixels.
	 * @return HTML with injected page styles.
	 */
	private String injectPageStyles(String html, double pageWidth, double pageHeight,
			double marginLeft, double marginRight, double marginTop, double marginBottom) {
		String pageStyle = "<style>@page {size: " + pageWidth + "px " + pageHeight
			+ "px; margin-left: " + marginLeft + "px; margin-right: " + marginRight
			+ "px; margin-top: " + marginTop + "px; margin-bottom: " + marginBottom
			+ "px; marks:crop;}</style>";

		// Try to inject before </head> if present
		if (html.contains("</head>")) {
			return html.replace("</head>", pageStyle + "</head>");
		}

		// Otherwise inject a complete head section after <html> if present
		if (html.contains("<html>")) {
			return html.replace("<html>", "<html><head>" + pageStyle + "</head>");
		}

		// As a fallback, construct valid HTML from content-only input
		// This happens when the user provides only content without HTML structure
		return "<html><head>" + pageStyle + "</head><body>" + html + "</body></html>";
	}

	@Override
	public boolean isSideEffectFree() {
		// PDF generation is a pure function with no side effects
		return true;
	}

	/**
	 * {@link ITextOutputDevice} that draws no text of the font size zero.
	 *
	 * <p>
	 * A page sets <code>font-size: 0</code> on a container to remove the gaps the white space between
	 * its inline blocks would leave. The renderer still draws that white space, and the PDF library
	 * refuses a font of size zero, so the whole conversion would fail for text nobody can see.
	 * </p>
	 */
	static final class VisibleTextOutputDevice extends ITextOutputDevice {

		private FSFont _font;

		VisibleTextOutputDevice(float dotsPerPoint) {
			super(dotsPerPoint);
		}

		@Override
		public void setFont(FSFont font) {
			_font = font;
			super.setFont(font);
		}

		@Override
		public void drawString(String s, float x, float y, JustificationInfo info) {
			if (_font != null && _font.getSize2D() <= 0) {
				return;
			}
			super.drawString(s, x, y, info);
		}

	}

	/**
	 * {@link ITextUserAgent} that fetches nothing: every resource the content refers to by a URL
	 * - an image, a stylesheet, a font, on the network or in the file system - is missing.
	 *
	 * <p>
	 * Resources embedded as {@code data:} URLs do not pass through
	 * {@link #openConnection(String)} and are rendered as usual, and so is the renderer's own
	 * default stylesheet, which it loads by its class path URL. Used for content the server must
	 * not act on, e.g. HTML an agent wrote: a URL in it would otherwise make the server request
	 * an address of the content's choosing.
	 * </p>
	 */
	static final class OfflineUserAgent extends ITextUserAgent {

		private static final String DEFAULT_STYLESHEET =
			new XhtmlNamespaceHandler().getDefaultStylesheet().map(StylesheetInfo::getUri).orElse(null);

		OfflineUserAgent(ITextOutputDevice device, int dotsPerPixel) {
			super(device, dotsPerPixel);
		}

		@Override
		protected URLConnection openConnection(String uri) throws IOException {
			if (uri != null && uri.equals(DEFAULT_STYLESHEET)) {
				return super.openConnection(uri);
			}
			throw new IOException("Resources are not fetched for this document: " + uri);
		}

	}

	/**
	 * {@link AbstractSimpleMethodBuilder} creating a {@link PdfFile} function.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<PdfFile> {

		/** Description of parameters for a {@link PdfFile}. */
		public static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("html")
			.optional("name", "document.pdf")
			.optional("pageSize")
			.optional("landscape", false)
			.optional("pageWidth")
			.optional("pageHeight")
			.optional("margin", "15mm")
			.optional("marginLeft")
			.optional("marginRight")
			.optional("marginTop")
			.optional("marginBottom")
			.optional("resolution", 150f)
			.optional("offline", false)
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public PdfFile build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new PdfFile(getConfig().getName(), args);
		}

	}

}
