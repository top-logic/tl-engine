/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.script;

import java.awt.Dimension;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.DoubleDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.image.util.ImageUtils;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.react.flow.server.svg.SvgTagWriter;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.data.Align;
import com.top_logic.react.flow.data.Alignment;
import com.top_logic.react.flow.data.GanttDecoration;
import com.top_logic.react.flow.data.GanttEdge;
import com.top_logic.react.flow.data.GanttEndpoint;
import com.top_logic.react.flow.data.GanttEnforce;
import com.top_logic.react.flow.data.GanttItem;
import com.top_logic.react.flow.data.GanttLayout;
import com.top_logic.react.flow.data.GanttLineDecoration;
import com.top_logic.react.flow.data.GanttPoint;
import com.top_logic.react.flow.data.GanttRangeDecoration;
import com.top_logic.react.flow.data.GanttRow;
import com.top_logic.react.flow.data.GanttSpan;
import com.top_logic.react.flow.data.Border;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.ClipBox;
import com.top_logic.react.flow.data.CompassLayout;
import com.top_logic.react.flow.data.ConnectorSymbol;
import com.top_logic.react.flow.data.Decoration;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.ColumnAlign;
import com.top_logic.react.flow.data.DiagramDirection;
import com.top_logic.react.flow.data.DropRegion;
import com.top_logic.react.flow.data.EdgeDecoration;
import com.top_logic.react.flow.data.Empty;
import com.top_logic.react.flow.data.Fill;
import com.top_logic.react.flow.data.FloatingLayout;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.GraphLayout;
import com.top_logic.react.flow.data.GridLayout;
import com.top_logic.react.flow.data.HorizontalLayout;
import com.top_logic.react.flow.data.Image;
import com.top_logic.react.flow.data.ImageAlign;
import com.top_logic.react.flow.data.ImageOrientation;
import com.top_logic.react.flow.data.ImageScale;
import com.top_logic.react.flow.data.LOD;
import com.top_logic.react.flow.data.LODVariant;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.OffsetPosition;
import com.top_logic.react.flow.data.Padding;
import com.top_logic.react.flow.data.Point;
import com.top_logic.react.flow.data.PolygonalChain;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Sized;
import com.top_logic.react.flow.data.SpaceDistribution;
import com.top_logic.react.flow.data.Stack;
import com.top_logic.react.flow.data.Sticky;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.Tooltip;
import com.top_logic.react.flow.data.TreeConnection;
import com.top_logic.react.flow.data.TreeConnector;
import com.top_logic.react.flow.data.TreeLayout;
import com.top_logic.react.flow.data.VerticalLayout;
import com.top_logic.react.flow.server.ui.AWTContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.Effect;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * Factory for flow chart diagram elements.
 *
 * @implNote The functions only build values. A function that takes elements of the diagram makes
 *           itself their parent, which changes its arguments: It is therefore declared with
 *           {@link Effect}, not with {@link SideEffectFree}.
 */
@ScriptPrefix("reactFlow")
public class FlowFactory extends TLScriptFunctions {
	
	/**
	 * Resource name (relative to {@link FlowFactory}) of the stylesheet embedded into an exported
	 * SVG.
	 */
	private static final String EXPORT_CSS = "tl-react-flow-export.css";

	/** Color of a Gantt line decoration created without color and color role. */
	static final String DEFAULT_LINE_DECORATION_COLOR = "#c02020";

	/** Color of a Gantt range decoration created without color and color role. */
	static final String DEFAULT_RANGE_DECORATION_COLOR = "rgba(255, 220, 120, 0.35)";

	/**
	 * Factory for {@link Diagram}s.
	 * 
	 * @param root
	 *        The root box to render.
	 * @param cssClass
	 *        The css class for the diagram.
	 * @param userObject
	 *        User object of the new diagram.
	 * @param fixedView
	 *        Whether the diagram is shown unscaled at its origin, without panning and zooming of
	 *        the whole diagram. Elements with a viewport of their own, such as a Gantt chart, still
	 *        scroll and zoom their content. Useful for a diagram showing only a Gantt chart, which
	 *        is laid out to the displayed area anyway.
	 * @return The newly created diagram.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create chart")
	public static Diagram chart(
		Box root,
		String cssClass,
		Object userObject,
		boolean fixedView
	) {
		return Diagram.create()
			.setRoot(nonNull(root))
			.setCssClass(cssClass)
			.setUserObject(userObject)
			.setFixedView(fixedView);
	}

	/**
	 * Creates a text element.
	 * 
	 * @param text
	 *        The actual text to render.
	 * @param strokeStyle
	 *        Stroke style for the text box.
	 * @param fillStyle
	 *        Style that is is used to fill the text box.
	 * @param fontFamily
	 *        Font family for the text.
	 * @param fontSize
	 *        Size of the text.
	 * @param fontWeight
	 *        Weight for the text
	 * @param cssClass
	 *        The css class for the text box.
	 * @param userObject
	 *        User object of the new text box.
	 * @param ellipsis
	 *        Whether a line that is wider than the box it is given is cut and ends with an
	 *        ellipsis ("…"), like <code>text-overflow: ellipsis</code> in CSS. The full text is
	 *        then shown as tooltip.
	 * @return The newly created text box.
	 */
	@SideEffectFree
	@Label("Create text")
	public static Box text(
		@Mandatory String text,
		String strokeStyle,
		String fillStyle,
		String fontFamily,
		double fontSize,
		String fontWeight,
		String cssClass,
		Object userObject,
		boolean ellipsis
	) {
		if (text == null) {
			return Empty.create().setUserObject(userObject);
		}

		String[] lines = text.split("\\r?\\n");
		if (lines.length > 1) {
			// This could be done better during layout, when the render context and text metrics are
			// known. Additionally, a line height setting could be given.
			return VerticalLayout.create().setContents(
				Arrays.stream(lines).map(line -> line.isBlank()
					? Sized.create().setMinHeight(12.0).setContent(Empty.create())
					: Text.create()
					.setValue(line)
					.setStrokeStyle(strokeStyle)
					.setFillStyle(fillStyle)
					.setFontFamily(fontFamily)
					.setFontSize(fontSize)
					.setFontWeight(fontWeight)
					.setCssClass(cssClass)
					.setEllipsis(ellipsis)).toList())
				.setGap(6)
				.setUserObject(userObject);
		} else {
			return Text.create()
				.setValue(text)
				.setStrokeStyle(strokeStyle)
				.setFillStyle(fillStyle)
				.setFontFamily(fontFamily)
				.setFontSize(fontSize)
				.setFontWeight(fontWeight)
				.setCssClass(cssClass)
				.setEllipsis(ellipsis)
				.setUserObject(userObject);
		}
	}

	/**
	 * Factory for {@link Align}.
	 * 
	 * @param content
	 *        The box to align.
	 * @param hAlign
	 *        Horizontal alignment for the content.
	 * @param vAlign
	 *        Vertical alignment for the content.
	 * @param cssClass
	 *        The css class for the aligned box.
	 * @param userObject
	 *        User object of the new aligned box.
	 * @return The new aligned box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Align")
	public static Decoration align(
		@Mandatory Box content,
		Alignment hAlign,
		Alignment vAlign,
		String cssClass,
		Object userObject
	) {
		return Align.create()
			.setXAlign(hAlign)
			.setYAlign(vAlign)
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link Sticky}.
	 *
	 * <p>
	 * The new box takes the whole width it is given, e.g. the width of a Gantt span, and keeps its
	 * content at the left edge of the visible time range while a Gantt chart scrolls horizontally,
	 * like <code>position: sticky</code> in CSS: if the box starts left of the visible area, its
	 * content moves to the left edge of the visible area, but at most so far that it still ends at
	 * the right edge of the box. Borders and backgrounds around the box stay in place, only the
	 * content moves. A level-of-detail box in the content chooses its variant by the width of the
	 * whole box.
	 * </p>
	 *
	 * <p>
	 * The box takes effect in the header and data rows of a Gantt chart.
	 * </p>
	 *
	 * @param content
	 *        The box to keep visible.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Sticky")
	public static Decoration sticky(
		@Mandatory Box content,
		String cssClass,
		Object userObject
	) {
		return Sticky.create()
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link Stack}.
	 * 
	 * <p>
	 * A {@link Stack} writes several boxes on top of each other.
	 * </p>
	 * 
	 * @param contents
	 *        The boxes to stack
	 * @param cssClass
	 *        The css class for the stacking box.
	 * @param userObject
	 *        User object of the new stacking box.
	 * @return The new stacking box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Stack elements")
	public static Stack stack(
			List<Box> contents,
			String cssClass,
			Object userObject) {
		return Stack.create()
			.setContents(contents)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Creates a level-of-detail box that renders one of {@code variants} depending on the
	 * available space.
	 *
	 * <p>
	 * Each entry of {@code variants} is either an {@link LODVariant} (created via
	 * {@link #lodVariant}) or a plain {@link Box} which is wrapped into a variant without
	 * additional gates. The variants are probed in declared order (richest first); the first
	 * one that fits the available width and height is rendered. The last entry serves as
	 * the unconditional fallback.
	 * </p>
	 *
	 * @param variants
	 *        Rendering variants from richest to most compact.
	 * @param fixedHeight
	 *        If positive, the LOD reports this height as its intrinsic height regardless of
	 *        the chosen variant. Useful for axis rows to avoid layout jitter when zooming.
	 * @param cssClass
	 *        The css class for the LOD box.
	 * @param userObject
	 *        User object of the new LOD box.
	 * @return The new LOD box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Level of detail")
	public static LOD lod(
			List<Object> variants,
			double fixedHeight,
			String cssClass,
			Object userObject) {
		LOD result = LOD.create()
			.setFixedHeight(fixedHeight)
			.setCssClass(cssClass)
			.setUserObject(userObject);
		if (variants != null) {
			for (Object v : variants) {
				if (v instanceof LODVariant lv) {
					result.addVariant(lv);
				} else if (v instanceof Box box) {
					result.addVariant(LODVariant.create().setContent(box));
				} else if (v != null) {
					throw new IllegalArgumentException(
						"LOD variant must be a Box or LODVariant, got: " + v.getClass().getName());
				}
			}
		}
		return result;
	}

	/**
	 * Creates a single {@link LODVariant} with optional zoom/width/height gates.
	 *
	 * @param content
	 *        Content rendered when this variant is chosen.
	 * @param minZoom
	 *        Optional minimum zoom factor; below this value the variant is skipped.
	 * @param minWidth
	 *        Optional minimum available width; below this value the variant is skipped.
	 * @param minHeight
	 *        Optional minimum available height; below this value the variant is skipped.
	 * @return The new LOD variant.
	 */
	@Effect(SideEffect.NONE)
	@Label("LOD variant")
	public static LODVariant lodVariant(
			Box content,
			double minZoom,
			double minWidth,
			double minHeight) {
		return LODVariant.create()
			.setContent(content)
			.setMinZoom(minZoom)
			.setMinWidth(minWidth)
			.setMinHeight(minHeight);
	}

	/**
	 * Creates a {@link Border} around the given content.
	 * 
	 * @param content
	 *        Content to create box for.
	 * @param top
	 *        Whether a border must be drawn at the top of the box.
	 * @param left
	 *        Whether a border must be drawn at the left side of the box.
	 * @param right
	 *        Whether a border must be drawn at the right side of the box.
	 * @param bottom
	 *        Whether a border must be drawn at the bottom of the box.
	 * @param thickness
	 *        Thickness of the border.
	 * @param stroke
	 *        Color of the border.
	 * @param dashes
	 *        Dashes of the border.
	 * @param cssClass
	 *        The css class for the border box.
	 * @param userObject
	 *        User object of the new border box.
	 * @return The new border box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create borders")
	public static Decoration border(
		Box content,
		@BooleanDefault(true) boolean top,
		@BooleanDefault(true) boolean left,
		@BooleanDefault(true) boolean right,
		@BooleanDefault(true) boolean bottom, 
		@DoubleDefault(1.0) double thickness,
		@StringDefault("black") @ScriptConversion(ToStyle.class) String stroke,
		List<Double> dashes,
		String cssClass,
		Object userObject
	) {
		if (dashes == null) {
			dashes = Collections.emptyList();
		}
		return com.top_logic.react.flow.data.Border.create().setThickness(thickness).setStrokeStyle(stroke)
			.setTop(top)
			.setLeft(left)
			.setRight(right)
			.setBottom(bottom)
			.setDashes(dashes)
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Fills the given content with a given color.
	 * 
	 * @param content
	 *        The content to fill with color.
	 * @param fill
	 *        The fill color of the box.
	 * @param cssClass
	 *        The css class for the fill box.
	 * @param userObject
	 *        User object of the new fill box.
	 * @return The new fill box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Fill")
	public static Decoration fill(
			Box content,
		@StringDefault("gray") @ScriptConversion(ToStyle.class) String fill,
		String cssClass,
		Object userObject
	) {
		return Fill.create()
			.setFillStyle(fill)
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for a box with an explicit position.
	 * 
	 * <p>
	 * This can be used in combination with {@link #floating(List, String, Object)}.
	 * </p>
	 * 
	 * @param content
	 *        The box to position.
	 * @param x
	 *        Desired X position of the box.
	 * @param y
	 *        Desired Y position of the box
	 * @param minWidth
	 *        Minimum width of the new {@link Box}.
	 * @param maxWidth
	 *        Maximium width of the new {@link Box}.
	 * @param width
	 *        Concrete desired width of the new {@link Box}
	 * @param minHeight
	 *        Minimum height of the new {@link Box}.
	 * @param maxHeight
	 *        Maximium height of the new {@link Box}.
	 * @param height
	 *        Concrete desired height of the new {@link Box}
	 * @param preserveAspectRatio
	 *        Whether the ration between width and height must be preserved.
	 * @param userObject
	 *        User object of the new fill box.
	 * @return The new positioned box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Explicit position")
	public static Box position(
			@Mandatory Box content,
			Double x,
			Double y,
			Double minWidth,
			Double maxWidth,
			Double width,
			Double minHeight,
			Double maxHeight,
			Double height,
			boolean preserveAspectRatio,
			Object userObject) {
		Sized sized = Sized.create().setPreserveAspectRatio(preserveAspectRatio);
		if (width != null) {
			// set width as min and max, eventually overridden by explicit values
			sized.setMinWidth(width).setMaxWidth(width);
		}
		if (minWidth != null) {
			sized.setMinWidth(minWidth);
		}
		if (maxWidth != null) {
			sized.setMaxWidth(maxWidth);
		}

		if (height != null) {
			// set height as min and max, eventually overridden by explicit values
			sized.setMinHeight(height).setMaxHeight(height);
		}
		if (minHeight != null) {
			sized.setMinHeight(minHeight);
		}
		if (maxHeight != null) {
			sized.setMaxHeight(maxHeight);
		}

		if (x != null) {
			sized.setDesiredX(x.doubleValue());
		}
		if (y != null) {
			sized.setDesiredY(y.doubleValue());
		}

		return sized
			.setContent(content)
				.setUserObject(userObject);
	}

	/**
	 * Factory for {@link Padding}.
	 * 
	 * @param content
	 *        The content to surround with padding.
	 * @param all
	 *        Padding for all sides.
	 * @param horizontal
	 *        Padding for both, left and right.
	 * @param vertical
	 *        Padding for both, top and bottom.
	 * @param top
	 *        Padding for the top side.
	 * @param left
	 *        Padding for the left side.
	 * @param right
	 *        Padding for the right side.
	 * @param bottom
	 *        Padding for the bottom side.
	 * @param cssClass
	 *        The css class for the padding box.
	 * @param userObject
	 *        User object of the new padding box.
	 * @return The new padding box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create padding")
	public static Box padding(
		@Mandatory Box content,
		Double all,
		Double horizontal,
		Double vertical,
		Double top,
		Double left,
		Double right,
		Double bottom,
		String cssClass,
		Object userObject
	) {
		Padding result = Padding.create();
		if (all != null) {
			result.setAll(all);
		}
		if (horizontal != null) {
			result.setHorizontal(horizontal);
		}
		if (vertical != null) {
			result.setVertical(vertical);
		}
		if (top != null) {
			result.setTop(top);
		}
		if (left != null) {
			result.setLeft(left);
		}
		if (right != null) {
			result.setRight(right);
		}
		if (bottom != null) {
			result.setBottom(bottom);
		}
		result.setContent(nonNull(content));
		result.setCssClass(cssClass);
		result.setUserObject(userObject);
		return result;
	}

	/**
	 * Factory for {@link HorizontalLayout}.
	 * 
	 * <p>
	 * Positions the contents side by side.
	 * </p>
	 * 
	 * @param contents
	 *        The elements to position.
	 * @param gap
	 *        Gap between the single boxes.
	 * @param distribution
	 *        How to handle extra space.
	 * @param cssClass
	 *        The css class for the horizontal box.
	 * @param userObject
	 *        User object of the new horizontal box.
	 * @return The new horizontal box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Align horizontal")
	public static Box horizontal(
		@Mandatory List<Box> contents,
		double gap,
		SpaceDistribution distribution,
		String cssClass,
		Object userObject
	) {
		if (contents.isEmpty()) {
			return Empty.create().setUserObject(userObject);
		}

		contents = noNullContent(contents);

		return HorizontalLayout.create()
			.setGap(gap)
			.setFill(distribution)
			.setContents(contents)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link VerticalLayout}.
	 * 
	 * <p>
	 * Positions the contents on top of each other.
	 * </p>
	 * 
	 * @param contents
	 *        The elements to position.
	 * @param gap
	 *        Gap between the single boxes.
	 * @param distribution
	 *        How to handle extra space.
	 * @param cssClass
	 *        The css class for the horizontal box.
	 * @param userObject
	 *        User object of the new horizontal box.
	 * @return The new horizontal box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Align vertical")
	public static Box vertical(
		@Mandatory List<Box> contents,
		double gap,
		SpaceDistribution distribution,
		String cssClass,
		Object userObject
	) {
		if (contents.isEmpty()) {
			return Empty.create().setUserObject(userObject);
		}

		contents = noNullContent(contents);

		return VerticalLayout.create().setGap(gap).setFill(distribution).setContents(contents)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link CompassLayout}.
	 * 
	 * <p>
	 * Positions four boxes around of a fifth box.
	 * </p>
	 * 
	 * @param center
	 *        Box to position others around.
	 * @param north
	 *        The box to position above the center.
	 * @param west
	 *        The box to position to the left of the center.
	 * @param east
	 *        The box to position to the right of the center.
	 * @param south
	 *        The box to position under the center.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create compass")
	public static CompassLayout compass(
		@Mandatory Box center,
		Box north,
		Box west,
		Box east,
		Box south,
		String cssClass,
		Object userObject
	) {
		return CompassLayout.create()
			.setCenter(center)
			.setNorth(north)
			.setWest(west)
			.setEast(east)
			.setSouth(south)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link GridLayout}.
	 * 
	 * @param contents
	 *        Each entry in the list represents a row in the grid; the list entry (itself a list)
	 *        contains the boxes top display in that row.
	 * @param gapX
	 *        The gap between the columns.
	 * @param gapY
	 *        The gap between the rows.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Grid")
	public static Box grid(
		@Mandatory List<List<Box>> contents,
		double gapX,
		double gapY,
		String cssClass,
		Object userObject
	) {
		int rows = contents.size();
		OptionalInt colsSearch = contents.stream().mapToInt(row -> row.size()).max();

		if (rows == 0 || colsSearch.isEmpty()) {
			return Empty.create().setUserObject(userObject);
		}

		int cols = colsSearch.getAsInt();
		GridLayout result = GridLayout.create().setCols(cols).setRows(rows).setGapX(gapX).setGapY(gapY);
		
		int y = 0;
		for (List<Box> row : contents) {
			if (row != null) {
				int x = 0;
				for (Box element : row) {
					if (element != null) {
						result.set(x, y, element);
					}
					x++;
				}
			}
			y++;
		}
		return result
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * A layout in which boxes can be positioned explicitly.
	 * 
	 * <p>
	 * Use in combination with
	 * {@link #position(Box, Double, Double, Double, Double, Double, Double, Double, Double, boolean, Object)}.
	 * </p>
	 * 
	 * @param contents
	 *        Contents of the new box.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create positioning box")
	public static Box floating(
			@Mandatory List<? extends Box> contents,
			String cssClass,
			Object userObject) {
		return FloatingLayout.create().setNodes(contents).setCssClass(cssClass).setUserObject(userObject);
	}

	/**
	 * Factory for {@link Empty} boxes that produce gaps.
	 * 
	 * @param minWidth
	 *        Minimum width for the empty space.
	 * @param minHeight
	 *        Minimum height for the empty space.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@SideEffectFree
	@Label("Empty box")
	public static Box empty(
		double minWidth,
		double minHeight,
		String cssClass,
		Object userObject
	) {
		return Empty.create()
			.setMinWidth(minWidth)
			.setMinHeight(minHeight)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Factory for {@link Image}.
	 * 
	 * <p>
	 * Displays an image.
	 * </p>
	 * 
	 * @param data
	 *        Source data for the image.
	 * @param width
	 *        Width of the image.
	 * @param height
	 *        Height of the image.
	 * @param align
	 *        Where the image is aligned.
	 * @param scale
	 *        Scaling instruction for the image.
	 * @param orientation
	 *        Orientation of the image.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@SideEffectFree
	@Label("Create image")
	public static Box image(
		@Mandatory Object data,
		Double width,
		Double height,
		ImageAlign align,
		ImageScale scale,
			ImageOrientation orientation,
		String cssClass,
		Object userObject
	) {
		if (data == null) {
			return Empty.create().setUserObject(userObject);
		}
		String href;
		try {
			href = data instanceof BinaryDataSource c
				? "data:" + c.getContentType() + ";base64,"
					+ Base64.getEncoder().encodeToString(StreamUtilities.readStreamContents(c.toData()))
				: SearchExpression.asString(data);
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		}
		
		double imgWidth;
		double imgHeight;
		findDim:
		if (width == null || height == null) {
			if (data instanceof BinaryDataSource c) {
				try {
					Dimension size = ImageUtils.getImageSize(c.toData());
					if (size != null) {
						imgWidth = size.width;
						imgHeight = size.height;
						break findDim;
					}
				} catch (IOException ex) {
					Logger.debug("Failed to access image.", ex, FlowFactory.class);
				}
			}
			imgWidth = 100;
			imgHeight = 100;
		} else {
			imgWidth = width.doubleValue();
			imgHeight = height.doubleValue();
		}
		
		Image result = Image.create()
			.setImgWidth(imgWidth)
			.setImgHeight(imgHeight)
			.setHref(href);
		if (orientation != null) {
			result.setOrientation(orientation);
		}
		if (align != null) {
			result.setAlign(align);
		}
		if (scale != null) {
			result.setScale(scale);
		}
		return result
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Creates a box that is user-selectable.
	 * 
	 * @param content
	 *        Actual content of the box.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Make selectable")
	public static Box selection(
			@Mandatory Box content,
		String cssClass,
		Object userObject
	) {
		return SelectableBox.create()
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}
	
	/**
	 * Creates box that responds to mouse click events.
	 *
	 * <p>
	 * A click with the left button selects the selectable element around or inside the box first and
	 * executes the handler afterwards; with the control or the shift key held, it only changes the
	 * selection. A click with another button leaves the selection as it is. A box whose handler runs a
	 * command that is not executable for the box does not respond to clicks.
	 * </p>
	 *
	 * <p>
	 * Where a box responds to the right button, the click executes its handler and no context menu
	 * opens. Everywhere else in the diagram, and on the box while it does not respond, the right button
	 * opens the context menu.
	 * </p>
	 * 
	 * @param content
	 *        The content box.
	 * @param clickHandler
	 *        The handler to execute when the mouse click event occurs.
	 * @param buttons
	 *        The buttons to react on. Without any, the box reacts on the left button.
	 * @param doubleClick
	 *        Whether to only react on double clicks.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @param arguments
	 *        Further values the handler uses for this box: a map from the names of the parameters the
	 *        handler declares to their values. A parameter without a value is empty.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("React on click")
	public static Box clickTarget(
			@Mandatory Box content,
			@Mandatory ClickHandler clickHandler,
			List<MouseButton> buttons,
			boolean doubleClick,
			String cssClass,
			Object userObject,
			Object arguments
			) {
		return ClickTarget.create()
			.setContent(nonNull(content))
			.setClickHandler(clickHandler)
			.setArguments(clickHandler == null ? arguments : clickHandler.checkArguments(arguments))
			.setButtons(buttons == null ? Collections.emptyList() : buttons)
			.setDoubleClick(doubleClick)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}
	
	/**
	 * Creates a box marking a target of the drops on the diagram.
	 *
	 * <p>
	 * A {@code <drop>} of a {@code <flow-diagram>} is made onto the innermost box under the pointer
	 * that is a drop region or has a user object. Onto a drop region with a user object, the drop's
	 * target is that user object. A drop region without one makes a drop on it a drop on the diagram
	 * as a whole, where no box inside the region with a user object or another drop region is under
	 * the pointer.
	 * </p>
	 *
	 * <p>
	 * The arguments tell a drop more than the target: which row of the node the region covers, say.
	 * The {@code <drop>} names the values it uses in its {@code parameters}. They also reach a drop on
	 * the diagram as a whole that is made on the region. The values may be objects, they stay on the
	 * server.
	 * </p>
	 *
	 * @param content
	 *        The content box.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        The object a drop on the region is made onto, {@code null} for a drop on the diagram as
	 *        a whole.
	 * @param arguments
	 *        A map with further values for a drop on the region, by the names of the parameters of the
	 *        drops: {@code {"location": $location}}. A parameter missing in the map has no value, a
	 *        name that is a parameter of no drop of the diagram is an error.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create drop region")
	public static Box dropRegion(
			@Mandatory Box content,
			String cssClass,
			Object userObject,
			Object arguments) {
		return DropRegion.create()
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setArguments(arguments)
			.setUserObject(userObject);
	}

	/**
	 * Creates box that displays a tooltip when the mouse hovers over its contents.
	 * 
	 * @param text
	 *        The tooltip to display
	 * @param content
	 *        The content box.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Add tooltip")
	public static Box tooltip(
			@Mandatory String text,
			@Mandatory Box content,
			String cssClass,
			Object userObject) {
		return Tooltip.create()
			.setText(text)
			.setContent(nonNull(content))
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Creates a tree layout.
	 *
	 * @param nodes
	 *        The nodes to layout.
	 * @param connections
	 *        Connections between nodes.
	 * @param gapX
	 *        Gap between the columns (levels) of tree nodes in the {@code direction} of the tree:
	 *        horizontal for {@code ltr} and {@code rtl}, vertical for {@code topdown} and
	 *        {@code bottomup}.
	 * @param gapY
	 *        Gap between children across the {@code direction} of the tree (for both siblings
	 *        and non-siblings): vertical for {@code ltr} and {@code rtl}, horizontal for
	 *        {@code topdown} and {@code bottomup}.
	 * @param sibblingGapY
	 *        Gap between children across the {@code direction} of the tree if they belong to the
	 *        same parent. The decorations of the connection to a node count as a part of the node.
	 * @param subtreeGapY
	 *        Gap between children across the {@code direction} of the tree if they belong to
	 *        different subtrees. The decorations of the connection to a node count as a part of the
	 *        node.
	 * @param stroke
	 *        The stroke style for connections.
	 * @param strokeWidth
	 *        The stroke width used for connections.
	 * @param direction
	 *        The direction in which the tree grows from a parent to its children: {@code ltr}
	 *        (from left to right, the default), {@code rtl} (from right to left), {@code topdown}
	 *        (from top to bottom) or {@code bottomup} (from bottom to top). The children are placed
	 *        in this direction from their parent, the siblings across it. The contents of the
	 *        nodes and the labels of the connections are placed, never rotated or mirrored. All
	 *        other options are formulated for the direction from left to right: {@code gapX} is
	 *        the gap between the levels of the tree, {@code sibblingGapY} and {@code subtreeGapY}
	 *        are the gaps across the direction, and a "column" is a level of the tree.
	 * @param compact
	 *        Whether subtrees move up into free space next to preceding subtrees. Without
	 *        {@code compact}, the subtree of a child starts below the complete subtree of the
	 *        preceding sibling. With {@code compact}, the subtree of a child is placed at the topmost
	 *        position where none of its nodes and lines conflicts with the subtrees of the preceding
	 *        siblings, e.g. directly below a sibling next to the deeper descendants of that sibling.
	 *        The order of the children and the configured gaps are kept. The space a subtree can
	 *        move into can be enlarged by a {@code columnOffset} on the connection to a preceding
	 *        sibling.
	 * @param parentAlign
	 *        Factor to determine the placement of the parent node relative to it's children across
	 *        the {@code direction} of the tree. With a value of zero the center of the parent node
	 *        is placed at the same Y coordinate (X coordinate for {@code topdown} and
	 *        {@code bottomup}) as the first of it's children. With a value of 1.0, the parent is aligned to its last child.
	 *        A value in between, places the parent corresponding to the ratio between the first and
	 *        the last child.
	 * @param parentOffset
	 *        Offset to add to the parent Y coordinate (X coordinate for {@code topdown} and
	 *        {@code bottomup}) after the alignment operation based on parent ratio.
	 * @param childSplitThreshold
	 *        Threshold above which a parent's children are split into a 2D sub-grid instead of a
	 *        single vertical column. The exact layout depends on {@code rowWise}: column-wise
	 *        splits the children column-major into sub-columns of at most
	 *        {@code childSplitThreshold} children with a per-column bus and a bottom-bridge,
	 *        row-wise splits them row-major into exactly {@code childSplitThreshold} sub-columns
	 *        and routes all subtrees to a single column to the right of the sub-grid behind one
	 *        shared vertical bus. A value of 0 disables sub-grid mode (single column per parent).
	 * @param rowWise
	 *        Selects the row-wise sub-grid algorithm. See {@code childSplitThreshold} for the
	 *        difference. Only relevant when {@code childSplitThreshold} triggers sub-grid mode.
	 * @param subGridCols
	 *        Number of sub-columns of the row-wise sub-grid. Only relevant when {@code rowWise}
	 *        is true. If {@code 0}, falls back to {@code childSplitThreshold}.
	 * @param subGridStartCol
	 *        Sub-column in which the first sub-grid child (child index 0) is placed; child
	 *        {@code n} lands in column {@code (n + subGridStartCol) mod C}. Only relevant when
	 *        {@code rowWise} is true. Defaults to {@code 0}.
	 * @param bridgeGapY
	 *        Vertical gap between the bottom of the deepest sub-grid column and the bottom-bridge
	 *        that connects all sub-grid columns. Only relevant in column-wise sub-grid mode (i.e.
	 *        when {@code childSplitThreshold} triggers sub-grid mode and {@code rowWise} is
	 *        false).
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        An arbitrary object to associate with the graphics element.
	 * @param columnAlign
	 *        How the nodes of a column are aligned to each other across the column. A column
	 *        consists of the nodes the layout places one below the other: the children of a
	 *        node, in a compact tree all nodes of the same depth below a common parent, and in a
	 *        sub-grid each sub-column on its own; in a row-wise sub-grid, the children of the
	 *        sub-grid's nodes, placed one below the other to the right of the sub-grid, form a
	 *        column as well. With {@code start} (the default) all nodes of a column start at the
	 *        same edge. With {@code anchor} the centers of the anchors of all nodes of a column
	 *        lie on one line; a node without an anchor of its own is aligned at its own center.
	 *        The column is then as wide as the largest extent of its nodes before plus the
	 *        largest extent after that line, {@code gapX} stays the minimum distance to the next
	 *        column. The parent of a column is not aligned with it.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create tree")
	public static Box tree(
		@Mandatory List<? extends Box> nodes, 
		@Mandatory List<? extends TreeConnection> connections,
		@DoubleDefault(40) double gapX, 
		Double gapY,
		Double sibblingGapY,
		Double subtreeGapY,
		DiagramDirection direction,
		@StringDefault("black") String stroke, 
		@DoubleDefault(1) double strokeWidth, 
		boolean compact,
		@DoubleDefault(0.5)
			double parentAlign,
		@DoubleDefault(0)
		double parentOffset,
		@IntDefault(0) int childSplitThreshold,
		boolean rowWise,
		@IntDefault(0) int subGridCols,
		@IntDefault(0) int subGridStartCol,
		Double bridgeGapY,
		String cssClass,
		Object userObject,
		ColumnAlign columnAlign
	) {
		TreeLayout result = TreeLayout.create()
			.setNodes(nodes.stream().filter(Objects::nonNull).toList())
			.setConnections(connections.stream().filter(Objects::nonNull).toList())
			.setGapX(gapX)
			.setDirection(direction)
			.setStrokeStyle(stroke)
			.setThickness(strokeWidth)
			.setCompact(compact)
			.setParentAlign(parentAlign)
			.setParentOffset(parentOffset)
			.setChildSplitThreshold(childSplitThreshold)
			.setRowWise(rowWise)
			.setSubGridCols(subGridCols)
			.setSubGridStartCol(subGridStartCol)
			.setColumnAlign(columnAlign == null ? ColumnAlign.START : columnAlign)
			.setCssClass(cssClass)
			.setUserObject(userObject);

		if (gapY != null) {
			result.setSibblingGapY(gapY);
			result.setSubtreeGapY(gapY);
		}
		if (sibblingGapY != null) {
			result.setSibblingGapY(sibblingGapY);
		}
		if (subtreeGapY != null) {
			result.setSubtreeGapY(subtreeGapY);
		}
		if (bridgeGapY != null) {
			result.setBridgeGapY(bridgeGapY);
		}

		return result;
	}

	/**
	 * Creates a connection for a tree layout.
	 * 
	 * @param parent
	 *        The parent node or connector that should be connected.
	 * @param child
	 *        The child node or connector to connect to the given child.
	 * @param thickness
	 *        the optional stroke width used for this connection. Default is taken from the tree
	 *        layout.
	 * @param strokeStyle
	 *        The optional stroke style for this connection. Default is taken from the tree layout.
	 * @param dashes
	 *        An optional dashes array for rendering the edge. Default is to use a solid stroke.
	 * @param decorations
	 *        Additional decorations to place on the edge.
	 * @param columnOffset
	 *        Number of columns by which the subtree of the child starts further out than without
	 *        the offset. The child and its descendants move this many columns outwards in the
	 *        column raster of the tree, the connection line from the parent is extended
	 *        accordingly. In a compact tree (see the parameter {@code compact} of the tree), the
	 *        following sibling subtrees move up into the columns that become free next to the
	 *        moved subtree, which reduces the height of the tree; without {@code compact} the
	 *        subtree is moved without saving height. If the parent arranges its children in a
	 *        row-wise sub-grid, the child keeps its cell in the sub-grid, and its descendants
	 *        start this many columns further out to the right of the sub-grid. A value of 0
	 *        places the child in the column directly next to its parent.
	 * 
	 * @return the new connection.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create connection")
	public static TreeConnection connection(
		@Mandatory Object parent,
		@Mandatory Object child,
		Double thickness,
		String strokeStyle,
		List<Double> dashes, 
		List<? extends EdgeDecoration> decorations,
		@IntDefault(0) int columnOffset
	) {
		if (parent == null) {
			return null;
		}
		if (dashes == null) {
			dashes = Collections.emptyList();
		}
		return TreeConnection.create()
			.setParent(asConnector(parent))
			.setChild(asConnector(child))
			.setThickness(thickness)
			.setStrokeStyle(strokeStyle)
			.setDashes(dashes)
			.setDecorations(decorations)
			.setColumnOffset(columnOffset);
	}

	private static TreeConnector asConnector(Object node) {
		return node instanceof TreeConnector connector ? connector : TreeConnector.create().setAnchor((Box) node);
	}

	/**
	 * A connector to attach to a node to connect.
	 * 
	 * @param content
	 *        The content to render as decoration.
	 * @param linePosition
	 *        A ratio of the length of the edge that determines the position where the content is
	 *        placed on the edge. A value of 0.0 places the content at the start position of the
	 *        edge. A value of 1.0 places the content at the end position of the edge.
	 * @param offsetPosition
	 *        The position of the content box that is matched with the line position.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        An arbitrary object to associate with the graphics element.
	 * 
	 * @return The new decoration.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create edge decoration")
	public static EdgeDecoration decoration(
			Box content,
			String cssClass,
			Object userObject,
			double linePosition,
			OffsetPosition offsetPosition) {
		return EdgeDecoration.create()
			.setContent(content)
			.setLinePosition(linePosition)
			.setOffsetPosition(offsetPosition)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * A connector to attach to a node to connect.
	 * 
	 * @param anchor
	 *        The connected box.
	 * @param pos
	 *        Position where the connector is displayed.
	 * @param symbol
	 *        The symbol to display.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create connector")
	public static TreeConnector connector(
		@Mandatory Box anchor,
		@DoubleDefault(0.5) double pos,
		ConnectorSymbol symbol,
		String cssClass,
		Object userObject
	) {
		if (anchor == null) {
			return null;
		}
		return TreeConnector.create()
			.setAnchor(anchor)
			.setConnectPosition(pos)
			.setSymbol(symbol)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	private static Box nonNull(Box content) {
		return content == null ? Empty.create() : content;
	}

	/**
	 * Returns a list in which <code>null</code> was replaces by {@link Empty}.
	 * 
	 * <p>
	 * The given list is not modified. The return value may be the given list or a new one.
	 * </p>
	 */
	private static List<Box> noNullContent(List<Box> contents) {
		int i = 0;
		int size = contents.size();
		for (; i < size; i++) {
			if (contents.get(i) == null) {
				break;
			}
		}
		if (i == size) {
			// No null
			return contents;
		}
		List<Box> result = new ArrayList<>(size);
		result.addAll(contents.subList(0, i));
		result.add(Empty.create());
		i++;
		for (; i < size; i++) {
			result.add(nonNull(contents.get(i)));
		}
		return result;
	}

	/**
	 * Creates a 2D {@link Point}.
	 * 
	 * @param x
	 *        X position of the point.
	 * @param y
	 *        Y position of the point.
	 * @return The new {@link Point}.
	 */
	@SideEffectFree
	@Label("2D point")
	public static Point point(double x, double y) {
		return Point.create().setX(x).setY(y);
	}

	private static PolygonalChain polygonalChain(
			List<Point> points,
			boolean closed,
			String fillStyle,
			String stroke,
			double thickness,
			List<Double> dashes,
			String cssClass,
			Object userObject) {
		if (dashes == null) {
			dashes = Collections.emptyList();
		}
		return PolygonalChain.create()
			.setPoints(points)
			.setClosed(closed)
			.setFillStyle(fillStyle)
			.setStrokeStyle(stroke)
			.setThickness(thickness)
			.setDashes(dashes)
			.setCssClass(cssClass)
			.setUserObject(userObject);

	}

	/**
	 * Creates a polygon, i.e. a closed polygonal chain.
	 * 
	 * @param points
	 *        The corners of the polygon.
	 * @param fillStyle
	 *        The style how the enclosed area is filled.
	 * @param stroke
	 *        The style of the stroke.
	 * @param thickness
	 *        The width of the stroke.
	 * @param dashes
	 *        Length of dashes for a dashed border.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create polygon")
	public static PolygonalChain polygon(
			List<Point> points,
			@StringDefault("none") String fillStyle,
			@StringDefault("black") @ScriptConversion(ToStyle.class) String stroke,
			@DoubleDefault(1) double thickness,
			List<Double> dashes,
			String cssClass,
			Object userObject) {
		return polygonalChain(points, true, fillStyle, stroke, thickness, dashes, cssClass, userObject);
	}

	/**
	 * Creates a polygonal chain
	 * 
	 * @param points
	 *        The corners of the polygon.
	 * @param fillStyle
	 *        The style how the enclosed area is filled.
	 * @param stroke
	 *        The style of the stroke.
	 * @param thickness
	 *        The width of the stroke.
	 * @param dashes
	 *        Length of dashes for a dashed border.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create poly line")
	public static PolygonalChain polyline(
			List<Point> points,
			@StringDefault("none") String fillStyle,
			@StringDefault("black") @ScriptConversion(ToStyle.class) String stroke,
			@DoubleDefault(1) double thickness,
			List<Double> dashes,
			String cssClass,
			Object userObject) {
		return polygonalChain(points, false, fillStyle, stroke, thickness, dashes, cssClass, userObject);
	}

	/**
	 * A {@link Box} whose contents are cut off when they become to large.
	 *
	 * @param content
	 *        The contents to clip.
	 * @param cssClass
	 *        The css class for the new box.
	 * @param userObject
	 *        User object of the new box.
	 * @return The new box.
	 */
	@Effect(SideEffect.NONE)
	@Label("Clip content")
	public static ClipBox clipbox(
			@Mandatory Box content,
			String cssClass,
			Object userObject) {
		return ClipBox.create()
			.setContent(content)
			.setUserObject(userObject)
			.setCssClass(cssClass);
	}

	/**
	 * Converts a flow chart diagram to SVG binary data.
	 *
	 * <p>
	 * This function renders the diagram to a standalone SVG document. The resulting SVG can be
	 * saved, displayed, or converted to other formats (e.g., PDF using {@code pdfFile()}).
	 * </p>
	 *
	 * <p>
	 * Usage examples:
	 * </p>
	 *
	 * <pre>
	 * <code>
	 * // Basic usage with default settings
	 * flowToSvg(flowChart(flowText("Hello")))
	 *
	 * // With custom filename and text size
	 * flowToSvg(
	 *     flowChart(flowVbox(flowText("Header"), flowText("Content"))),
	 *     filename: "my-chart.svg",
	 *     textSize: 14.0
	 * )
	 *
	 * // With fixed dimensions
	 * flowToSvg($myDiagram, width: 800.0, height: 600.0)
	 *
	 * // Combined with PDF generation
	 * pdfFile(flowToSvg($diagram), "chart.pdf")
	 * </code>
	 * </pre>
	 *
	 * @param diagram
	 *        The diagram to render.
	 * @param filename
	 *        The filename for the resulting SVG file.
	 * @param textSize
	 *        The font size in points used for text measurement during layout.
	 * @param width
	 *        The fixed width of the SVG <code>viewBox</code>, or <code>null</code> for auto-sizing
	 *        based on content.
	 * @param height
	 *        The fixed height of the SVG <code>viewBox</code>, or <code>null</code> for auto-sizing
	 *        based on content.
	 * @return {@link BinaryData} containing the SVG document with content type
	 *         <code>"image/svg+xml"</code>.
	 */
	@Effect(SideEffect.NONE)
	@Label("Export as SVG")
	public static BinaryData toSvg(
			@Mandatory Diagram diagram,
			@StringDefault("diagram.svg") String filename,
			@DoubleDefault(12.0) double textSize,
			Double width,
			Double height) {
		// Ensure .svg extension
		if (!filename.toLowerCase().endsWith(".svg")) {
			filename = filename + ".svg";
		}

		// Create render context for text measurement
		AWTContext context = new AWTContext((float) textSize);

		// Perform layout calculation
		diagram.layout(context);

		// Set viewBox dimensions
		Box root = diagram.getRoot();
		if (width != null && height != null) {
			diagram.setViewBoxWidth(width);
			diagram.setViewBoxHeight(height);
		} else if (width != null) {
			diagram.setViewBoxWidth(width);
			diagram.setViewBoxHeight(root.getHeight());
		} else if (height != null) {
			diagram.setViewBoxWidth(root.getWidth());
			diagram.setViewBoxHeight(height);
		} else {
			diagram.setViewBoxWidth(root.getWidth());
			diagram.setViewBoxHeight(root.getHeight());
		}

		// Ensure viewBox origin is set
		if (diagram.getViewBoxX() == 0 && diagram.getViewBoxY() == 0) {
			diagram.setViewBoxX(0);
			diagram.setViewBoxY(0);
		}

		// Render to SVG. The font defaults the layout measured with are embedded by
		// Diagram.draw(SvgWriter, RenderContext, CharSequence).
		StringWriter buffer = new StringWriter();
		try (TagWriter tagWriter = new TagWriter(buffer);
				SvgTagWriter svgWriter = new SvgTagWriter(tagWriter)) {
			diagram.draw(svgWriter, context, exportStyles());
		} catch (IOException ex) {
			throw new RuntimeException("Failed to generate SVG: " + ex.getMessage(), ex);
		}

		// Convert to binary data
		byte[] svgBytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
		return BinaryDataFactory.createBinaryData(svgBytes, "image/svg+xml", filename);
	}

	/**
	 * The stylesheet embedded into an exported SVG so that it renders outside the application
	 * without an external stylesheet.
	 *
	 * <p>
	 * The stylesheet is a class path resource next to {@link FlowFactory} and not the screen
	 * stylesheet of the diagram: The exported SVG must stay renderable by Apache Batik, which
	 * supports CSS2 only.
	 * </p>
	 *
	 * @return The CSS rules, or {@code null} if the stylesheet cannot be read.
	 */
	private static CharSequence exportStyles() {
		try (InputStream in = FlowFactory.class.getResourceAsStream(EXPORT_CSS)) {
			if (in == null) {
				Logger.warn("Missing SVG export styles: " + EXPORT_CSS, FlowFactory.class);
				return null;
			}
			StringWriter buffer = new StringWriter();
			StreamUtilities.copyReaderWriterContents(new InputStreamReader(in, StandardCharsets.UTF_8), buffer);
			return buffer.toString();
		} catch (IOException ex) {
			Logger.error("Failed to read SVG export styles: " + EXPORT_CSS, ex, FlowFactory.class);
			return null;
		}
	}

	/**
	 * Creates a graph layout that arranges nodes using hierarchical (layered) layout.
	 *
	 * @param nodes
	 *        The nodes to arrange.
	 * @param edges
	 *        The edges connecting nodes.
	 * @param layerGap
	 *        Gap between layers.
	 * @param nodeGap
	 *        Gap between nodes in the same layer.
	 * @param cssClass
	 *        The CSS class.
	 * @param userObject
	 *        User object.
	 * @return The new graph layout.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create graph layout")
	public static Box graphLayout(
			@Mandatory List<? extends Box> nodes,
			@Mandatory List<? extends GraphEdge> edges,
			@DoubleDefault(60) double layerGap,
			@DoubleDefault(30) double nodeGap,
			String cssClass,
			Object userObject) {
		return GraphLayout.create()
			.setNodes(nodes.stream().filter(Objects::nonNull).toList())
			.setEdges(edges.stream().filter(Objects::nonNull).toList())
			.setLayerGap(layerGap)
			.setNodeGap(nodeGap)
			.setCssClass(cssClass)
			.setUserObject(userObject);
	}

	/**
	 * Creates an edge for a graph layout.
	 *
	 * @param source
	 *        The source node.
	 * @param target
	 *        The target node.
	 * @param priority
	 *        Layout priority for cycle-breaking. Higher values prevent edge reversal. Use 3 for
	 *        inheritance (must always point upward), 2 for composition, 1 for normal references.
	 * @param sourceSymbol
	 *        Symbol at the source end (e.g. diamond for composition).
	 * @param targetSymbol
	 *        Symbol at the target end (e.g. filled arrow for inheritance).
	 * @param strokeStyle
	 *        Stroke color.
	 * @param thickness
	 *        Line thickness.
	 * @param dashes
	 *        Dash pattern.
	 * @param decorations
	 *        Edge decorations.
	 * @param selectable
	 *        Whether the edge can be interactively selected by the user.
	 * @param userObject
	 *        Application object backing the edge, or {@code null}.
	 * @return The new edge.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create graph edge")
	public static GraphEdge graphEdge(
			@Mandatory Box source,
			@Mandatory Box target,
			int priority,
			ConnectorSymbol sourceSymbol,
			ConnectorSymbol targetSymbol,
			@StringDefault("black") String strokeStyle,
			@DoubleDefault(1) double thickness,
			List<Double> dashes,
			List<? extends EdgeDecoration> decorations,
			boolean selectable,
			Object userObject) {
		GraphEdge edge = GraphEdge.create()
			.setSource(source)
			.setTarget(target)
			.setPriority(priority)
			.setStrokeStyle(strokeStyle)
			.setThickness(thickness)
			.setSelectable(selectable);
		if (userObject != null) {
			edge.setUserObject(userObject);
		}
		if (sourceSymbol != null) {
			edge.setSourceSymbol(sourceSymbol);
		}
		if (targetSymbol != null) {
			edge.setTargetSymbol(targetSymbol);
		}
		if (dashes != null) {
			edge.setDashes(dashes);
		}
		if (decorations != null) {
			edge.setDecorations(decorations);
		}
		return edge;
	}

	/**
	 * Creates a row for a Gantt layout.
	 *
	 * @param model
	 *        The application object backing this row.
	 * @param label
	 *        The rendering content shown in the row header.
	 * @param children
	 *        Child rows forming a hierarchy, or {@code null} for a leaf row.
	 * @param acceptsDrop
	 *        Whether items may be dropped into this row during drag. Defaults to {@code true}.
	 * @param backgroundColor
	 *        Background color of the row lane, or {@code null} for a transparent lane.
	 * @param borderColor
	 *        Stroke color of the row lane border, or {@code null} for no border.
	 * @param rowPadding
	 *        Vertical padding (top and bottom) inside the row, in pixels.
	 * @param minContentHeight
	 *        Minimum content height for this row, in pixels.
	 * @return The new row.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt row")
	public static GanttRow ganttRow(
			@Mandatory Object model,
			@Mandatory Box label,
			List<GanttRow> children,
			Boolean acceptsDrop,
			String backgroundColor,
			String borderColor,
			Double rowPadding,
			Double minContentHeight) {
		GanttRow row = GanttRow.create()
			.setUserObject(model)
			.setLabel(label);
		if (children != null) {
			row.setChildren(children);
		}
		if (acceptsDrop != null) {
			row.setAcceptsDrop(acceptsDrop);
		}
		if (backgroundColor != null) row.setBackgroundColor(backgroundColor);
		if (borderColor != null) row.setBorderColor(borderColor);
		if (rowPadding != null) row.setRowPadding(rowPadding);
		if (minContentHeight != null) row.setMinContentHeight(minContentHeight);
		return row;
	}

	/**
	 * Creates a span item (a bar covering a start-to-end range) for a Gantt layout.
	 *
	 * @param model
	 *        The application object backing this item.
	 * @param rowModel
	 *        The application object of the row this item belongs to.
	 * @param box
	 *        The rendering content of the item.
	 * @param start
	 *        Start position on the axis.
	 * @param end
	 *        End position on the axis; must satisfy {@code end >= start}.
	 * @param canMove
	 *        Convenience flag setting both {@code canMoveTime} and {@code canMoveRow}, or
	 *        {@code null} to leave them untouched.
	 * @param canMoveTime
	 *        Whether the user may drag the item along the axis.
	 * @param canMoveRow
	 *        Whether the user may drag the item to another row.
	 * @param canResize
	 *        Convenience flag setting both {@code canResizeStart} and {@code canResizeEnd}, or
	 *        {@code null} to leave them untouched.
	 * @param canResizeStart
	 *        Whether the user may drag the start edge to change the start.
	 * @param canResizeEnd
	 *        Whether the user may drag the end edge to change the end.
	 * @param canBeEdge
	 *        Convenience flag setting both {@code canBeEdgeSource} and {@code canBeEdgeTarget}, or
	 *        {@code null} to leave them untouched.
	 * @param canBeEdgeSource
	 *        Whether a new dependency edge may originate from this item.
	 * @param canBeEdgeTarget
	 *        Whether a new dependency edge may terminate at this item.
	 * @param validDropTargets
	 *        Business objects of the rows where this item may be dropped, or {@code null} for all
	 *        drop-accepting rows.
	 * @return The new span item.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt span item")
	public static GanttSpan ganttSpan(
			@Mandatory Object model,
			@Mandatory Object rowModel,
			@Mandatory Box box,
			double start,
			double end,
			Boolean canMove,
			Boolean canMoveTime,
			Boolean canMoveRow,
			Boolean canResize,
			Boolean canResizeStart,
			Boolean canResizeEnd,
			Boolean canBeEdge,
			Boolean canBeEdgeSource,
			Boolean canBeEdgeTarget,
			List<Object> validDropTargets) {
		GanttSpan span = GanttSpan.create()
			.setUserObject(model)
			.setRowModel(rowModel)
			.setBox(box)
			.setStart(start).setEnd(end);
		if (canMove != null) { span.setCanMoveTime(canMove); span.setCanMoveRow(canMove); }
		if (canMoveTime != null) span.setCanMoveTime(canMoveTime);
		if (canMoveRow != null) span.setCanMoveRow(canMoveRow);
		if (canResize != null) { span.setCanResizeStart(canResize); span.setCanResizeEnd(canResize); }
		if (canResizeStart != null) span.setCanResizeStart(canResizeStart);
		if (canResizeEnd != null) span.setCanResizeEnd(canResizeEnd);
		if (canBeEdge != null) { span.setCanBeEdgeSource(canBeEdge); span.setCanBeEdgeTarget(canBeEdge); }
		if (canBeEdgeSource != null) span.setCanBeEdgeSource(canBeEdgeSource);
		if (canBeEdgeTarget != null) span.setCanBeEdgeTarget(canBeEdgeTarget);
		if (validDropTargets != null) span.setValidDropTargets(validDropTargets);
		return span;
	}

	/**
	 * Creates a point item (a marker at a single axis position) for a Gantt layout.
	 *
	 * @param model
	 *        The application object backing this item.
	 * @param rowModel
	 *        The application object of the row this item belongs to.
	 * @param box
	 *        The rendering content of the item.
	 * @param at
	 *        Position of the point on the axis.
	 * @param canMove
	 *        Convenience flag setting both {@code canMoveTime} and {@code canMoveRow}, or
	 *        {@code null} to leave them untouched.
	 * @param canMoveTime
	 *        Whether the user may drag the item along the axis.
	 * @param canMoveRow
	 *        Whether the user may drag the item to another row.
	 * @param canBeEdge
	 *        Convenience flag setting both {@code canBeEdgeSource} and {@code canBeEdgeTarget}, or
	 *        {@code null} to leave them untouched.
	 * @param canBeEdgeSource
	 *        Whether a new dependency edge may originate from this item.
	 * @param canBeEdgeTarget
	 *        Whether a new dependency edge may terminate at this item.
	 * @return The new point item.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt point item")
	public static GanttPoint ganttPoint(
			@Mandatory Object model,
			@Mandatory Object rowModel,
			@Mandatory Box box,
			double at,
			Boolean canMove,
			Boolean canMoveTime,
			Boolean canMoveRow,
			Boolean canBeEdge,
			Boolean canBeEdgeSource,
			Boolean canBeEdgeTarget) {
		GanttPoint milestone = GanttPoint.create()
			.setUserObject(model)
			.setRowModel(rowModel)
			.setBox(box)
			.setAt(at);
		if (canMove != null) { milestone.setCanMoveTime(canMove); milestone.setCanMoveRow(canMove); }
		if (canMoveTime != null) milestone.setCanMoveTime(canMoveTime);
		if (canMoveRow != null) milestone.setCanMoveRow(canMoveRow);
		if (canBeEdge != null) { milestone.setCanBeEdgeSource(canBeEdge); milestone.setCanBeEdgeTarget(canBeEdge); }
		if (canBeEdgeSource != null) milestone.setCanBeEdgeSource(canBeEdgeSource);
		if (canBeEdgeTarget != null) milestone.setCanBeEdgeTarget(canBeEdgeTarget);
		return milestone;
	}

	/**
	 * Creates a dependency edge between two Gantt items.
	 *
	 * @param model
	 *        The application object backing this edge.
	 * @param sourceModel
	 *        The application object identifying the source item.
	 * @param sourceEndpoint
	 *        Which end of the source item the edge attaches to.
	 * @param targetModel
	 *        The application object identifying the target item.
	 * @param targetEndpoint
	 *        Which end of the target item the edge attaches to.
	 * @param enforce
	 *        Constraint enforcement mode, or {@code null} for {@link GanttEnforce#NONE}.
	 * @param strokeColor
	 *        Fixed stroke color for the normal (non-violated) state, or {@code null} to draw the
	 *        edge in the color of its role. Takes precedence over the role.
	 * @param strokeWidth
	 *        Line thickness in pixels for the normal state.
	 * @param dashes
	 *        Dash pattern for the normal state, or {@code null} for a solid line.
	 * @param violatedStrokeColor
	 *        Fixed stroke color applied when the dependency is violated (the source endpoint lies
	 *        after the target endpoint), or {@code null} to draw a violated edge in the color of
	 *        its violated role. Takes precedence over the role.
	 * @param violatedStrokeWidth
	 *        Line thickness when the constraint is violated.
	 * @param violatedDashes
	 *        Dash pattern applied when the constraint is violated.
	 * @param sourceSymbol
	 *        Symbol at the source end, pointing into the source item, or {@code null} for no
	 *        symbol.
	 * @param targetSymbol
	 *        Symbol at the target end, pointing into the target item (e.g. filled arrow), or
	 *        {@code null} for no symbol.
	 * @param strokeRole
	 *        Color role of the edge in the normal state, a {@link ValueColor} or its name, or
	 *        {@code null} for {@link ValueColor#NEUTRAL}. The role follows the theme and the dark
	 *        mode.
	 * @param violatedStrokeRole
	 *        Color role of the edge while the dependency is violated, a {@link ValueColor} or its
	 *        name, or {@code null} for {@link ValueColor#ERROR}.
	 * @return The new edge.
	 */
	@SideEffectFree
	@Label("Create Gantt edge")
	public static GanttEdge ganttEdge(
			@Mandatory Object model,
			@Mandatory Object sourceModel,
			@Mandatory GanttEndpoint sourceEndpoint,
			@Mandatory Object targetModel,
			@Mandatory GanttEndpoint targetEndpoint,
			GanttEnforce enforce,
			String strokeColor,
			Double strokeWidth,
			List<Double> dashes,
			String violatedStrokeColor,
			Double violatedStrokeWidth,
			List<Double> violatedDashes,
			ConnectorSymbol sourceSymbol,
			ConnectorSymbol targetSymbol,
			@NullDefault ValueColor strokeRole,
			@NullDefault ValueColor violatedStrokeRole) {
		GanttEdge edge = GanttEdge.create()
			.setUserObject(model)
			.setSourceModel(sourceModel).setSourceEndpoint(sourceEndpoint)
			.setTargetModel(targetModel).setTargetEndpoint(targetEndpoint)
			.setEnforce(enforce != null ? enforce : GanttEnforce.NONE);
		if (strokeColor != null) edge.setStrokeColor(strokeColor);
		if (strokeWidth != null) edge.setStrokeWidth(strokeWidth);
		if (dashes != null && !dashes.isEmpty()) edge.setDashes(dashes);
		if (violatedStrokeColor != null) edge.setViolatedStrokeColor(violatedStrokeColor);
		if (violatedStrokeWidth != null) edge.setViolatedStrokeWidth(violatedStrokeWidth);
		if (violatedDashes != null && !violatedDashes.isEmpty()) edge.setViolatedDashes(violatedDashes);
		if (sourceSymbol != null) edge.setSourceSymbol(sourceSymbol);
		if (targetSymbol != null) edge.setTargetSymbol(targetSymbol);
		if (strokeRole != null) edge.setStrokeRole(strokeRole.getExternalName());
		if (violatedStrokeRole != null) edge.setViolatedStrokeRole(violatedStrokeRole.getExternalName());
		return edge;
	}

	/**
	 * Creates a line decoration overlaid on a Gantt chart at a single axis position.
	 *
	 * @param model
	 *        The application object backing this decoration.
	 * @param at
	 *        Position of the line on the axis.
	 * @param color
	 *        Fixed stroke color of the line. Takes precedence over the color role. Without color
	 *        and color role, the line is drawn in a default color.
	 * @param label
	 *        Rendering content shown as the line's label.
	 * @param relevantFor
	 *        Business objects this decoration is relevant for, or {@code null}.
	 * @param canMove
	 *        Whether the user may drag the line to another position.
	 * @param strokeWidth
	 *        Stroke width of the line, in pixels.
	 * @param dashes
	 *        Dash pattern, or {@code null} for a solid line.
	 * @param colorRole
	 *        Color role of the line, a {@link ValueColor} or its name, used if no color is given.
	 *        The role follows the theme and the dark mode.
	 * @return The new line decoration.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt line decoration")
	public static GanttLineDecoration ganttLineDeco(
			@Mandatory Object model,
			double at,
			String color,
			Box label,
			List<Object> relevantFor,
			Boolean canMove,
			Double strokeWidth,
			List<Double> dashes,
			@NullDefault ValueColor colorRole) {
		GanttLineDecoration deco = GanttLineDecoration.create()
			.setUserObject(model)
			.setAt(at)
			.setLabel(label);
		applyColor(deco, color, colorRole, DEFAULT_LINE_DECORATION_COLOR);
		if (relevantFor != null) {
			deco.setRelevantForModels(relevantFor);
		}
		if (canMove != null) deco.setCanMove(canMove);
		if (strokeWidth != null) deco.setStrokeWidth(strokeWidth);
		if (dashes != null && !dashes.isEmpty()) deco.setDashes(dashes);
		return deco;
	}

	/**
	 * Creates a range decoration overlaid on a Gantt chart covering an axis range.
	 *
	 * @param model
	 *        The application object backing this decoration.
	 * @param from
	 *        Start position of the range on the axis.
	 * @param to
	 *        End position of the range on the axis; must satisfy {@code to >= from}.
	 * @param color
	 *        Fixed fill color of the range. Takes precedence over the color role. Without color
	 *        and color role, the range is filled in a default color.
	 * @param label
	 *        Rendering content shown as the range's label.
	 * @param relevantFor
	 *        Business objects this decoration is relevant for, or {@code null}.
	 * @param canMove
	 *        Whether the user may drag the range to another position.
	 * @param canResize
	 *        Whether the user may drag the range's edges to resize it.
	 * @param colorRole
	 *        Color role of the range, a {@link ValueColor} or its name, used if no color is given.
	 *        The role follows the theme and the dark mode.
	 * @return The new range decoration.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt range decoration")
	public static GanttRangeDecoration ganttRangeDeco(
			@Mandatory Object model,
			double from,
			double to,
			String color,
			Box label,
			List<Object> relevantFor,
			Boolean canMove,
			Boolean canResize,
			@NullDefault ValueColor colorRole) {
		GanttRangeDecoration deco = GanttRangeDecoration.create()
			.setUserObject(model)
			.setFrom(from).setTo(to)
			.setLabel(label);
		applyColor(deco, color, colorRole, DEFAULT_RANGE_DECORATION_COLOR);
		if (relevantFor != null) {
			deco.setRelevantForModels(relevantFor);
		}
		if (canMove != null) deco.setCanMove(canMove);
		if (canResize != null) deco.setCanResize(canResize);
		return deco;
	}

	/**
	 * Sets the color of a decoration: the given fixed color, otherwise the given role, otherwise
	 * the given default color.
	 */
	private static void applyColor(GanttDecoration deco, String color, ValueColor colorRole,
			String defaultColor) {
		if (color != null) {
			deco.setColor(color);
		} else if (colorRole != null) {
			deco.setColorRole(colorRole.getExternalName());
		} else {
			deco.setColor(defaultColor);
		}
	}

	/**
	 * Creates a Gantt layout from its rows, items, edges, and decorations.
	 *
	 * @param rootRows
	 *        The root rows of the row forest.
	 * @param items
	 *        All items placed in the chart.
	 * @param edges
	 *        Dependency edges between items, or {@code null} for none.
	 * @param decorations
	 *        Decorations overlaid on the chart, or {@code null} for none.
	 * @param rangeMin
	 *        Lowest position on the time axis, in layout units (pixels at zoom 1.0).
	 * @param rangeMax
	 *        Highest position on the time axis, in layout units (pixels at zoom 1.0).
	 * @param initialZoom
	 *        Initial zoom factor (pixels per position unit), or {@code null} to fit the time axis
	 *        into the width available for the chart, until the user zooms with Ctrl+wheel.
	 *        Initialises the dynamic zoom field on the layout.
	 * @param snapTo
	 *        Granularity for client-side drag snapping, in position units (not pixels).
	 *        {@code null} or {@code 1.0} means snap to the nearest integer position unit.
	 * @param frozenRows
	 *        Number of leading root rows forming the frozen header, or {@code null} for none.
	 * @return The new Gantt layout.
	 */
	@Effect(SideEffect.NONE)
	@Label("Create Gantt layout")
	public static GanttLayout gantt(
			@Mandatory List<GanttRow> rootRows,
			@Mandatory List<GanttItem> items,
			List<GanttEdge> edges,
			List<GanttDecoration> decorations,
			double rangeMin,
			double rangeMax,
			Double initialZoom,
			Double snapTo,
			Integer frozenRows) {

		// 1. Assign row IDs depth-first, build userObject -> rowId index.
		java.util.Map<Object, String> _rowIdByModel = new java.util.HashMap<>();
		long[] _rowCounter = { 0 };
		for (GanttRow _root : rootRows) {
			assignRowIds(_root, _rowCounter, _rowIdByModel);
		}

		// 2. Assign item IDs, resolve their rowId from rowModel via the index.
		java.util.Map<Object, String> _itemIdByModel = new java.util.HashMap<>();
		long _itemCounter = 0;
		for (GanttItem _item : items) {
			String _id = "gi-" + (++_itemCounter);
			_item.setId(_id);
			Object _rowModel = _item.getRowModel();
			String _rowId = _rowIdByModel.get(_rowModel);
			if (_rowId == null) {
				throw new IllegalArgumentException(
					"Gantt item refers to unknown row business object: " + _rowModel);
			}
			_item.setRowId(_rowId);
			if (_item.getUserObject() != null) {
				_itemIdByModel.put(_item.getUserObject(), _id);
			}
			// Resolve validDropTargets (business objects) to validDropTargetIds.
			java.util.List<Object> _dropTargets = _item.getValidDropTargets();
			if (_dropTargets != null && !_dropTargets.isEmpty()) {
				java.util.List<String> _dropIds = new java.util.ArrayList<>(_dropTargets.size());
				for (Object _target : _dropTargets) {
					String _targetRowId = _rowIdByModel.get(_target);
					if (_targetRowId != null) {
						_dropIds.add(_targetRowId);
					}
				}
				_item.setValidDropTargetIds(_dropIds);
			}
		}

		// 3. Resolve edge source/target.
		long _edgeCounter = 0;
		if (edges != null) {
			for (GanttEdge _edge : edges) {
				_edge.setId("ge-" + (++_edgeCounter));
				_edge.setSourceItemId(requireItemId(_itemIdByModel, _edge.getSourceModel(), "source"));
				_edge.setTargetItemId(requireItemId(_itemIdByModel, _edge.getTargetModel(), "target"));
			}
		}

		// 4. Resolve decoration relevantFor.
		long _decoCounter = 0;
		if (decorations != null) {
			for (GanttDecoration _deco : decorations) {
				_deco.setId("gd-" + (++_decoCounter));
				List<Object> _models = _deco.getRelevantForModels();
				if (_models != null && !_models.isEmpty()) {
					java.util.List<String> _ids = new java.util.ArrayList<>(_models.size());
					for (Object _m : _models) {
						String _rowId = _rowIdByModel.get(_m);
						if (_rowId == null) {
							throw new IllegalArgumentException(
								"Gantt decoration relevantFor references unknown row: " + _m);
						}
						_ids.add(_rowId);
					}
					_deco.setRelevantFor(_ids);
				}
			}
		}

		// 5. Build the layout.
		double startZoom = initialZoom != null ? initialZoom : 1.0;
		GanttLayout layout = GanttLayout.create()
			.setRootRows(rootRows)
			.setItems(items)
			.setRangeMin(rangeMin)
			.setRangeMax(rangeMax)
			.setInitialZoom(startZoom)
			.setZoom(startZoom)
			.setFitWidth(initialZoom == null)
			.setSnapTo(snapTo != null ? snapTo : 1.0);
		if (edges != null) {
			layout.setEdges(edges);
		}
		if (decorations != null) {
			layout.setDecorations(decorations);
		}
		if (frozenRows != null && frozenRows > 0) {
			layout.setFrozenRows(frozenRows);
		}
		List<Box> contents = new java.util.ArrayList<>(items.size());
		for (GanttItem it : items) {
			if (it.getBox() != null) {
				contents.add(it.getBox());
			}
		}
		for (GanttRow root : rootRows) {
			addRowLabelsToContents(root, contents);
		}
		if (decorations != null) {
			for (GanttDecoration deco : decorations) {
				if (deco.getLabel() != null) {
					contents.add(deco.getLabel());
				}
			}
		}
		layout.setContents(contents);
		return layout;
	}

	private static void assignRowIds(GanttRow _row, long[] _counter, java.util.Map<Object, String> _idx) {
		String _id = "gr-" + (++_counter[0]);
		_row.setId(_id);
		if (_row.getUserObject() != null) {
			_idx.put(_row.getUserObject(), _id);
		}
		for (GanttRow _child : _row.getChildren()) {
			assignRowIds(_child, _counter, _idx);
		}
	}

	private static String requireItemId(java.util.Map<Object, String> _idx, Object _model, String _role) {
		String _id = _idx.get(_model);
		if (_id == null) {
			throw new IllegalArgumentException(
				"Gantt edge refers to unknown " + _role + " item business object: " + _model);
		}
		return _id;
	}

	private static void addRowLabelsToContents(GanttRow row, List<Box> contents) {
		Box label = row.getLabel();
		if (label != null) {
			contents.add(label);
		}
		for (GanttRow child : row.getChildren()) {
			addRowLabelsToContents(child, contents);
		}
	}

}
