/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.grid;

import static com.top_logic.model.util.TLModelUtil.*;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.element.layout.create.CreateTypeOptions;
import com.top_logic.element.meta.gui.FormStructureCreation;
import com.top_logic.element.meta.schema.ElementSchema;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.element.structured.StructuredElementFactory;
import com.top_logic.layout.DisplayContext;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLClass;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * {@link CommandHandler} that can create {@link StructuredElement}s in a {@link GridComponent} context.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class GenericStructureCreateHandler extends AbstractCommandHandler {

	/**
	 * Configuration option to choose a {@link CreateContextSelector}.
	 */
	public static final String CONTEXT_SELECTOR_PROPERTY = "contextSelector";

	/**
	 * Configuration option for the node type to create.
	 * 
	 * @see StructuredElement#createChild(String, String)
	 */
	public static final String NODE_TYPE_PROPERTY = "nodeType";

	/**
	 * Configuration option computing the type to create from the create context.
	 * 
	 * @see Config#getTypeOptions()
	 */
	public static final String TYPE_OPTIONS_PROPERTY = "type-options";

	/**
	 * Configuration options for {@link GenericStructureCreateHandler}.
	 */
	public interface Config extends AbstractCommandHandler.Config {

		/**
		 * The name of the node type of the structure element to create.
		 * 
		 * <p>
		 * Only relevant, if no {@link #getTypeOptions()} are given.
		 * </p>
		 */
		@Name(NODE_TYPE_PROPERTY)
		String getNodeType();

		/**
		 * Computation of the type to create.
		 * 
		 * <p>
		 * The options are evaluated with the parent of the new element (as chosen by
		 * {@link #getContextSelector()}) as context model. The command is executable, if the
		 * options {@link CreateTypeOptions#supportsContext(Object) support} the parent and
		 * {@link CreateTypeOptions#getDefaultType(Object, List) choose a type} from the
		 * {@link CreateTypeOptions#getPossibleTypes(Object) possible types}. The chosen type is
		 * created.
		 * </p>
		 * 
		 * <p>
		 * If not given, an element of the type with the name {@link #getNodeType()} is created.
		 * </p>
		 */
		@Name(TYPE_OPTIONS_PROPERTY)
		PolymorphicConfiguration<? extends CreateTypeOptions> getTypeOptions();

		/**
		 * Algorithm deciding about the parent element and the position of the new element.
		 */
		@Name(CONTEXT_SELECTOR_PROPERTY)
		PolymorphicConfiguration<? extends CreateContextSelector> getContextSelector();

	}

	final CreateContextSelector _contextSelector;

	final class ChildTypePossibleInCreateContext implements ExecutabilityRule {
		@Override
		public ExecutableState isExecutable(LayoutComponent aComponent, Object model, Map<String, Object> someValues) {
			Object context = _contextSelector.getCreateContext((GridComponent) aComponent);
			if (! (context instanceof StructuredElement)) {
				return ExecutableState.NOT_EXEC_HIDDEN;
			}
			StructuredElement parent = (StructuredElement) context;
			if (_typeOptions != null) {
				if (getOptionsType(parent) != null) {
					return ExecutableState.EXECUTABLE;
				} else {
					return ExecutableState.NOT_EXEC_HIDDEN;
				}
			}
			if (localNames(parent.getChildrenTypes()).contains(getNodeType())) {
				return ExecutableState.EXECUTABLE;
			} else {
				return ExecutableState.NOT_EXEC_HIDDEN;
			}
		}
	}

	private String _nodeType;

	private final CreateTypeOptions _typeOptions;

	/**
	 * Creates a {@link GenericStructureCreateHandler} from configuration.
	 */
	public GenericStructureCreateHandler(InstantiationContext context, Config config) {
		super(context, config);
		
		_nodeType = config.getNodeType();
		_contextSelector = context.getInstance(config.getContextSelector());
		_typeOptions = context.getInstance(config.getTypeOptions());
	}

	/**
	 * The node type to create.
	 * 
	 * @see StructuredElement#createChild(String, String)
	 */
	String getNodeType() {
		return _nodeType;
	}
	
	@Override
	public HandlerResult handleCommand(DisplayContext aContext, LayoutComponent aComponent, Object model, Map<String, Object> someArguments) {
		GridComponent grid = (GridComponent) aComponent;
		
		StructuredElement createContext = (StructuredElement) _contextSelector.getCreateContext(grid);
		String typeName;
		TLClass type;
		if (_typeOptions != null) {
			type = getOptionsType(createContext);
			if (type == null) {
				return HandlerResult.error(I18NConstants.NO_NEW_OBJECT_FOR_THIS_CONTEXT__CONTEXT.fill(createContext));
			}
			typeName = ElementSchema.getElementType(type.getModule().getName(), type.getName());
		} else {
			String structureName = createContext.getStructureName();
			StructuredElementFactory factory = StructuredElementFactory.getInstanceForStructure(structureName);
			type = factory.getNodeType(createContext, getNodeType());
			typeName = ElementSchema.getElementType(structureName, getNodeType());
		}
		grid.startCreation(typeName, type,
			FormStructureCreation.INSTANCE, _contextSelector.getPosition(grid, createContext), createContext, model);
		
		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * The type to create below the given parent as chosen by the configured
	 * {@link Config#getTypeOptions()}, <code>null</code> if no type can be created there.
	 */
	TLClass getOptionsType(StructuredElement parent) {
		if (!_typeOptions.supportsContext(parent)) {
			return null;
		}
		return _typeOptions.getDefaultType(parent, _typeOptions.getPossibleTypes(parent));
	}

	@Override
	@Deprecated
	public ExecutabilityRule createExecutabilityRule() {
		return new ChildTypePossibleInCreateContext();
	}

}
