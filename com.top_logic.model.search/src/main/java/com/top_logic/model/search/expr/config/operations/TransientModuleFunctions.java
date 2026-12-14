/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.element.config.DefinitionReader;
import com.top_logic.element.config.ExtendsConfig;
import com.top_logic.element.config.ModelConfig;
import com.top_logic.element.config.ModuleConfig;
import com.top_logic.element.config.ObjectTypeConfig;
import com.top_logic.element.config.annotation.TLSingletons;
import com.top_logic.element.meta.schema.ElementSchemaConstants;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;
import com.top_logic.model.config.TypeConfig;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script functions creating transient modules of the model.
 *
 * <p>
 * A transient module is defined like a module of a model definition file
 * (<code>*.model.xml</code>), but belongs to no model of the application: it lives as long as the
 * script result that refers to it, and only transient objects can be created from its classes.
 * </p>
 */
@ScriptPrefix("instantiate")
public class TransientModuleFunctions extends TLScriptFunctions {

	private static final String MODEL_START =
		"<" + ElementSchemaConstants.ROOT_ELEMENT + " xmlns=\"" + ElementSchemaConstants.MODEL_6_NS + "\">";

	private static final String MODEL_END = "</" + ElementSchemaConstants.ROOT_ELEMENT + ">";

	/**
	 * Creates a transient module from the definition of a module in a model definition file.
	 *
	 * <p>
	 * The definition is a <code>module</code> element as in a model definition file
	 * (<code>*.model.xml</code>), without the enclosing <code>model</code> element and without
	 * namespace declaration. It may declare classes, enumerations, attributes, references and
	 * annotations, e.g. <code>i18n-key</code> for the labels of types and attributes in several
	 * languages, or <code>id-column</code> for the attribute naming an object.
	 * </p>
	 *
	 * <p>
	 * The types of the module may use the types of the application model, e.g.
	 * <code>tl.core:String</code> as type of an attribute, or a class of the application as
	 * target of a reference. A class of the module can only extend classes of the same module. The
	 * module is not entered into the application model; its types are reached through the result
	 * of the function. Objects of its classes are created with
	 * <code>new($type, transient: true)</code>.
	 * </p>
	 *
	 * <p>
	 * The function creates no persistent data, so it can be used in a script that must not modify
	 * anything.
	 * </p>
	 *
	 * @param definition
	 *        The definition of the module, a <code>module</code> element of a model definition
	 *        file.
	 * @return A dictionary mapping the name of each class, enumeration and datatype of the new
	 *         module to the type, in the order of their declaration, e.g.
	 *         <code>$types["Month"]</code>.
	 */
	@Label("Create a transient module")
	@SideEffectFree
	public static Map<String, TLType> module(@Mandatory String definition) {
		ModuleConfig moduleConfig = parse(definition);
		checkTransient(moduleConfig);

		TLModel applicationModel = ModelService.getApplicationModel();
		if (applicationModel.getModule(moduleConfig.getName()) != null) {
			throw new TopLogicException(I18NConstants.ERROR_MODULE_EXISTS__NAME.fill(moduleConfig.getName()));
		}

		BufferingProtocol log = new BufferingProtocol();
		TLModule module;
		try {
			module = DynamicModelService.loadTransientModule(log, applicationModel, moduleConfig);
		} catch (RuntimeException ex) {
			throw invalid(log, ex);
		}
		if (log.hasErrors()) {
			throw invalid(log, null);
		}

		Map<String, TLType> result = new LinkedHashMap<>();
		for (TLType type : module.getTypes()) {
			if (type instanceof TLAssociation) {
				// Created internally for the references of the module.
				continue;
			}
			result.put(type.getName(), type);
		}
		return result;
	}

	private static ModuleConfig parse(String definition) {
		String xml = MODEL_START + definition + MODEL_END;
		BinaryData content =
			BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml", "module.model.xml");
		BufferingProtocol log = new BufferingProtocol();
		ModelConfig model;
		try {
			model = DefinitionReader.readElementConfig(new DefaultInstantiationContext(log), content, null, false);
		} catch (IOException | RuntimeException ex) {
			throw invalid(log, ex);
		}
		List<ModuleConfig> modules = List.copyOf(model.getModules());
		if (modules.size() != 1) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_ONE_MODULE__COUNT.fill(modules.size()));
		}
		return modules.get(0);
	}

	/**
	 * Rejects what a transient module cannot have: persistent singletons, and generalizations
	 * from other modules, since a transient class can only extend transient classes.
	 */
	private static void checkTransient(ModuleConfig moduleConfig) {
		TLSingletons singletons = moduleConfig.getAnnotation(TLSingletons.class);
		if (singletons != null && !singletons.getSingletons().isEmpty()) {
			throw new TopLogicException(
				I18NConstants.ERROR_TRANSIENT_MODULE_SINGLETONS__NAME.fill(moduleConfig.getName()));
		}
		for (TypeConfig type : moduleConfig.getTypes()) {
			if (!(type instanceof ObjectTypeConfig objectType)) {
				continue;
			}
			for (ExtendsConfig generalization : objectType.getGeneralizations()) {
				String moduleName = generalization.getModuleName();
				if (moduleName != null && !moduleName.equals(moduleConfig.getName())) {
					throw new TopLogicException(I18NConstants.ERROR_TRANSIENT_GENERALIZATION__TYPE_GENERALIZATION
						.fill(type.getName(), moduleName + ':' + generalization.getTypeName()));
				}
			}
		}
	}

	private static TopLogicException invalid(BufferingProtocol log, Throwable cause) {
		String problem;
		if (log.hasErrors()) {
			problem = String.join(" ", log.getErrors());
		} else if (cause != null) {
			problem = ExceptionUtil.getFullMessage(cause);
		} else {
			problem = "";
		}
		return new TopLogicException(I18NConstants.ERROR_INVALID_MODULE_DEFINITION__PROBLEM.fill(problem), cause);
	}

}
