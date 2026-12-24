/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.dnd;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutComponentScope;
import com.top_logic.mig.html.layout.MainLayout;

/**
 * Utilities for implementing drag'n drop in controls.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class DnD {

	private static final Function<Object, Maybe<? extends ModelName>> ERROR_ON_CALL_SCRIPTING_NOT_ENABLED =
		context -> {
			throw new IllegalStateException("Function must only be called when scripting is enabled.");
		};

	/**
	 * Prefix of a drag'n drop data url.
	 * 
	 * <p>
	 * A data URL is composed on the client during a drag'n drop operation. After the drop, it is
	 * transmitted to the server-side representation of the drop target. By parsing this URL, the
	 * drop target is able to find the drag source and identify the dragged object.
	 * </p>
	 */
	public static final String DND_DATA_PREFIX = "dnd://";

	/**
	 * @implNote '/' can not be used as separator, because a part of the data string contains the
	 *           qualified name of a component which already contains '/'.
	 */
	private static final char DND_DATA_SEPARATOR = '|';

	/**
	 * Control command parameter that receives the drag data URL.
	 * 
	 * @see #DND_DATA_PREFIX
	 */
	public static final String DATA_PARAM = "data";

	/**
	 * Looks up the drag data parameter from the arguments map and parses its contents.
	 * 
	 * @param context
	 *        The command {@link DisplayContext}.
	 * @param arguments
	 *        The control command arguments.
	 * @return The {@link DndData} that identifies the dragged object.
	 */
	public static DndData getDndData(DisplayContext context, Map<String, ?> arguments) {
		String dataUrl = (String) arguments.get(DnD.DATA_PARAM);
		if (!dataUrl.startsWith(DnD.DND_DATA_PREFIX)) {
			return null;
		}
		return parse(context, dataUrl);
	}

	private static DndData parse(DisplayContext context, String dataUrl) {
		int scopeStartIndex = DnD.DND_DATA_PREFIX.length();
		int scopeEndIndex = dataUrl.indexOf(DnD.DND_DATA_SEPARATOR, scopeStartIndex);
		int controlStartIndex = scopeEndIndex + 1;
		int controlEndIndex = dataUrl.indexOf(DnD.DND_DATA_SEPARATOR, controlStartIndex);
		int refStartIndex = controlEndIndex + 1;

		String scopeName = dataUrl.substring(scopeStartIndex, scopeEndIndex);
		String controlId = dataUrl.substring(controlStartIndex, controlEndIndex);
		String dataId = dataUrl.substring(refStartIndex);

		LayoutComponentScope frameScope = getScope(context, scopeName).getEnclosingFrameScope();
		DragSourceSPI source = (DragSourceSPI) frameScope.getCommandListener(controlId);
		if (source == null) {
			// Control was removed in the meanwhile.
			return null;
		}
		Collection<?> data = getDragData(dataId, source);
		Function<Object, Maybe<? extends ModelName>> naming = getDragDataName(dataId, source);
		return new DndData(source, data, naming);
	}

	private static LayoutComponent getScope(DisplayContext context, String scopeName) {
		ComponentName componentName;
		try {
			componentName = ComponentName.newConfiguredName(DATA_PARAM, scopeName);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
		LayoutComponent component = MainLayout.getMainLayout(context.getLayoutContext()).getComponentByName(componentName);
		if (component == null) {
			throw new ConfigurationError(I18NConstants.UNKNOWN_COMPONENT__NAME.fill(scopeName));
		}
		return component;
	}

	private static Collection<?> getDragData(String dataId, DragSourceSPI source) {
		return source.getDragData(dataId);
	}

	private static Function<Object, Maybe<? extends ModelName>> getDragDataName(String dataId, DragSourceSPI source) {
		if (ScriptingRecorder.isRecordingActive()) {
			return context -> createNameForDragData(dataId, source, context);
		} else {
			return ERROR_ON_CALL_SCRIPTING_NOT_ENABLED;
		}
	}

	private static Maybe<? extends ModelName> createNameForDragData(String dataId, DragSourceSPI source,
			Object context) {
		Maybe<? extends ModelName> specialName = source.getDragDataName(context, dataId);
		if (specialName.hasValue()) {
			return specialName;
		}
		/* Try to build a name for the concrete business object that is dragged. */
		return ModelResolver.buildModelNameIfAvailable(context, source.getDragData(dataId));
	}
}
