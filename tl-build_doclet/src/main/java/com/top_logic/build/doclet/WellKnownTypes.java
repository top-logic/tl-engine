/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.doclet;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Well known types, methods and classes.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class WellKnownTypes {

	private static final String LABEL_ANNOTATION = "com.top_logic.basic.config.annotation.Label";

	private static final String ABSTRACT_ANNOTATION = "com.top_logic.basic.config.annotation.Abstract";

	private static final String NAME_ANNOTATION = "com.top_logic.basic.config.annotation.Name";

	private static final String SCRIPT_PREFIX_ANNOTATION =
		"com.top_logic.model.search.expr.config.operations.ScriptPrefix";

	private static final String EXTERNAL_ANNOTATION = "com.top_logic.basic.config.annotation.External";

	private static final String FACTORY_ANNOTATION = "com.top_logic.basic.config.annotation.Factory";

	private static final String NO_SCRIPT_IMPLEMENTATION_ANNOTATION =
		"com.top_logic.basic.config.script.NoScriptImplementation";

	private static final String SCRIPT_HIDDEN_ANNOTATION = "com.top_logic.basic.config.script.ScriptHidden";

	private static final String KEY_ANNOTATION = "com.top_logic.basic.config.annotation.Key";

	private static final String FORMAT_ANNOTATION = "com.top_logic.basic.config.annotation.Format";

	private static final String INSTANCE_FORMAT_ANNOTATION = "com.top_logic.basic.config.annotation.InstanceFormat";

	private static final String BINDING_ANNOTATION = "com.top_logic.basic.config.annotation.Binding";

	private static final String LIST_BINDING_ANNOTATION = "com.top_logic.basic.config.annotation.ListBinding";

	private static final String MAP_BINDING_ANNOTATION = "com.top_logic.basic.config.annotation.MapBinding";

	private static final String DERIVED_ANNOTATION = "com.top_logic.basic.config.annotation.Derived";

	private static final String DERIVED_REF_ANNOTATION = "com.top_logic.basic.config.annotation.DerivedRef";

	private static final String CONTAINER_ANNOTATION = "com.top_logic.basic.config.annotation.Container";

	private static final String IN_APP_ANNOTATION = "com.top_logic.basic.annotation.InApp";

	private static final String TEMPLATE_VARIABLE_ANNOTATION = "com.top_logic.layout.basic.TemplateVariable";

	private static final String CUSTOM_KEY_ANNOTATION = "com.top_logic.basic.i18n.CustomKey";

	private static final String USES_SECURITY_ANNOTATION =
		"com.top_logic.model.search.expr.config.operations.UsesSecurity";

	private static final String EVAL_CONTEXT_TYPE = "com.top_logic.model.search.expr.EvalContext";

	private static final String CALL_SOURCE_TYPE = "com.top_logic.model.search.expr.config.dom.Expr";

	TypeMirror _tlScriptFunctionsType;

	TypeMirror _configType;

	TypeMirror _errorType;

	TypeMirror _exceptionType;

	TypeMirror _polymorphicConfigurationType;

	TypeMirror _configuredInstanceType;

	TypeMirror _collectionType;

	TypeMirror _mapType;

	TypeMirror _i18nConstantsType;

	TypeMirror _themeConstantsType;

	TypeMirror _withPropertiesType;

	TypeMirror _serviceCategoryType;

	List<TypeMirror> _reskeyTypes;

	TypeElement _objectType;

	TypeMirror _overridesAnnotation;

	TypeMirror _deprecatedAnnotation;

	TypeMirror _nameAnnotation;

	ExecutableElement _nameValue;

	TypeMirror _scriptPrefixAnnotation;

	ExecutableElement _scriptPrefixValue;

	TypeMirror _abstractAnnotation;

	TypeMirror _externalAnnotation;

	TypeMirror _factoryAnnotation;

	TypeMirror _noScriptImplementationAnnotation;

	TypeMirror _scriptHiddenAnnotation;

	TypeMirror _keyAnnotation;

	TypeMirror _formatAnnotation;

	TypeMirror _instanceFormatAnnotation;

	List<TypeMirror> _bindingAnnotations;

	List<TypeMirror> _derivedAnnotations;

	TypeMirror _labelAnnotation;

	ExecutableElement _labelValue;

	ExecutableElement _labelOption;

	TypeMirror _templateVariableAnnotation;

	ExecutableElement _templateVariableName;

	TypeMirror _customKeyAnnotation;

	ExecutableElement _customKeyValue;

	TypeMirror _instantiationContext;

	private final Elements _elements;

	private final Types _types;

	TypeMirror _inAppAnnotation;

	TypeMirror _usesSecurityAnnotation;

	private final List<TypeMirror> _scriptContextTypes;

	/**
	 * Creates a new {@link WellKnownTypes}.
	 */
	public WellKnownTypes(Elements elementUtils, Types types) {
		_elements = elementUtils;
		_types = types;
		_objectType = typeElement("java.lang.Object");
		_errorType = typeMirror("java.lang.Error");
		_exceptionType = typeMirror("java.lang.Exception");
		_overridesAnnotation = typeMirror("java.lang.Override");
		_deprecatedAnnotation = typeMirror("java.lang.Deprecated");
		_configType = typeMirror("com.top_logic.basic.config.ConfigurationItem");
		_polymorphicConfigurationType = typeMirror("com.top_logic.basic.config.PolymorphicConfiguration");
		_configuredInstanceType = typeMirror("com.top_logic.basic.config.ConfiguredInstance");
		_collectionType = typeMirror("java.util.Collection");
		_mapType = typeMirror("java.util.Map");
		_i18nConstantsType = typeMirror("com.top_logic.basic.i18n.I18NConstantsBase");
		_themeConstantsType = typeMirror("com.top_logic.layout.basic.IconsBase");
		_withPropertiesType = typeMirror("com.top_logic.layout.template.WithProperties");
		_serviceCategoryType = typeMirror("com.top_logic.basic.module.ServiceCategory");
		_tlScriptFunctionsType = typeMirror("com.top_logic.model.search.expr.config.operations.TLScriptFunctions");
		_reskeyTypes = Arrays.asList(
			typeMirror("com.top_logic.basic.util.ResKey"),
			typeMirror("com.top_logic.basic.util.ResKey1"),
			typeMirror("com.top_logic.basic.util.ResKey2"),
			typeMirror("com.top_logic.basic.util.ResKey3"),
			typeMirror("com.top_logic.basic.util.ResKey4"),
			typeMirror("com.top_logic.basic.util.ResKey5"),
			typeMirror("com.top_logic.basic.util.ResKeyN"));
		_instantiationContext = typeMirror("com.top_logic.basic.config.InstantiationContext");
		_inAppAnnotation = typeMirror(IN_APP_ANNOTATION);
		_usesSecurityAnnotation = typeMirror(USES_SECURITY_ANNOTATION);
		_scriptContextTypes = Arrays.asList(
			typeMirror(EVAL_CONTEXT_TYPE),
			typeMirror(CALL_SOURCE_TYPE));
		_abstractAnnotation = typeMirror(ABSTRACT_ANNOTATION);
		_externalAnnotation = typeMirror(EXTERNAL_ANNOTATION);
		_factoryAnnotation = typeMirror(FACTORY_ANNOTATION);
		_noScriptImplementationAnnotation = typeMirror(NO_SCRIPT_IMPLEMENTATION_ANNOTATION);
		_scriptHiddenAnnotation = typeMirror(SCRIPT_HIDDEN_ANNOTATION);
		_keyAnnotation = typeMirror(KEY_ANNOTATION);
		_formatAnnotation = typeMirror(FORMAT_ANNOTATION);
		_instanceFormatAnnotation = typeMirror(INSTANCE_FORMAT_ANNOTATION);
		_bindingAnnotations = Arrays.asList(
			typeMirror(BINDING_ANNOTATION),
			typeMirror(LIST_BINDING_ANNOTATION),
			typeMirror(MAP_BINDING_ANNOTATION));
		_derivedAnnotations = Arrays.asList(
			typeMirror(DERIVED_ANNOTATION),
			typeMirror(DERIVED_REF_ANNOTATION),
			typeMirror(CONTAINER_ANNOTATION));
		TypeElement name = typeElement(NAME_ANNOTATION);
		if (name != null) {
			_nameAnnotation = name.asType();
			_nameValue = methodByName(name, "value");
		} else {
			// May happen during tests.
		}
		TypeElement label = typeElement(LABEL_ANNOTATION);
		if (label != null) {
			_labelAnnotation = label.asType();
			_labelValue = methodByName(label, "value");
			_labelOption = methodByNameOptional(label, "option");
		} else {
			// May happen during tests.
		}
		TypeElement templateVariable = typeElement(TEMPLATE_VARIABLE_ANNOTATION);
		if (templateVariable != null) {
			_templateVariableAnnotation = templateVariable.asType();
			_templateVariableName = methodByName(templateVariable, "value");
		} else {
			// May happen during tests.
		}
		TypeElement scriptPrefix = typeElement(SCRIPT_PREFIX_ANNOTATION);
		if (scriptPrefix != null) {
			_scriptPrefixAnnotation = scriptPrefix.asType();
			_scriptPrefixValue = methodByName(scriptPrefix, "value");
		}
		TypeElement customKey = typeElement(CUSTOM_KEY_ANNOTATION);
		if (customKey != null) {
			_customKeyAnnotation = customKey.asType();
			_customKeyValue = methodByName(customKey, "value");
		} else {
			// May happen during tests.
		}
	}

	private ExecutableElement methodByName(Element type, String methodName) {
		return type.getEnclosedElements().stream()
			.filter(elem -> elem.getKind() == ElementKind.METHOD)
			.filter(elem -> elem.getSimpleName().contentEquals(methodName))
			.map(ExecutableElement.class::cast)
			.findFirst().get();
	}

	private ExecutableElement methodByNameOptional(Element type, String methodName) {
		return type.getEnclosedElements().stream()
			.filter(elem -> elem.getKind() == ElementKind.METHOD)
			.filter(elem -> elem.getSimpleName().contentEquals(methodName))
			.map(ExecutableElement.class::cast)
			.findFirst().orElse(null);
	}

	private TypeMirror typeMirror(String className) {
		TypeElement typeElement = typeElement(className);
		if (typeElement == null) {
			return null;
		}
		return typeElement.asType();
	}

	private TypeElement typeElement(String className) {
		return _elements.getTypeElement(className);
	}

	/**
	 * Determines the {@value #TEMPLATE_VARIABLE_ANNOTATION} annotation.
	 */
	public Optional<String> getTemplateVariableName(Element element) {
		AnnotationMirror annotation = getAnnotation(element, _templateVariableAnnotation);
		if (annotation != null) {
			return Optional.ofNullable((String) annotation.getElementValues().get(_templateVariableName).getValue());
		}

		return Optional.empty();
	}

	/**
	 * Determines the {@value #CUSTOM_KEY_ANNOTATION} annotation.
	 */
	public Optional<String> getCustomKey(Element element) {
		AnnotationMirror annotation = getAnnotation(element, _customKeyAnnotation);
		if (annotation != null) {
			return Optional.ofNullable((String) annotation.getElementValues().get(_customKeyValue).getValue());
		}

		return Optional.empty();
	}

	/**
	 * Determines the {@value #LABEL_ANNOTATION} annotation.
	 */
	public Optional<String> getAnnotatedLabel(Element element) {
		AnnotationMirror annotation = getAnnotation(element, _labelAnnotation);
		if (annotation != null) {
			return Optional.ofNullable((String) annotation.getElementValues().get(_labelValue).getValue());
		}

		return Optional.empty();
	}

	/**
	 * Determines the {@code option} attribute of the {@value #LABEL_ANNOTATION} annotation: the
	 * label of the annotated type itself, when its main label is an instance rendering template.
	 */
	public Optional<String> getAnnotatedOptionLabel(Element element) {
		if (_labelOption == null) {
			return Optional.empty();
		}
		AnnotationMirror annotation = getAnnotation(element, _labelAnnotation);
		if (annotation != null) {
			// Only explicitly given values are present; the empty default means "no option label".
			AnnotationValue value = annotation.getElementValues().get(_labelOption);
			if (value != null) {
				String label = (String) value.getValue();
				if (!label.isEmpty()) {
					return Optional.of(label);
				}
			}
		}

		return Optional.empty();
	}

	/**
	 * Determines the {@value #NAME_ANNOTATION} annotation.
	 */
	public Optional<String> getAnnotatedName(Element element) {
		AnnotationMirror annotation = getAnnotation(element, _nameAnnotation);
		if (annotation != null) {
			return Optional.ofNullable((String) annotation.getElementValues().get(_nameValue).getValue());
		}

		return Optional.empty();
	}

	/**
	 * The prefix that a class of TL-Script functions declares for the names of its functions.
	 */
	public Optional<String> getScriptPrefix(TypeElement functionsClass) {
		if (_scriptPrefixAnnotation == null) {
			return Optional.empty();
		}
		AnnotationMirror annotation = getAnnotation(functionsClass, _scriptPrefixAnnotation);
		return annotation == null ? Optional.empty()
			: Optional.of((String) annotation.getElementValues().get(_scriptPrefixValue).getValue());
	}

	/**
	 * Whether the {@link Override} annotation is present.
	 */
	public boolean hasOverrideAnnotation(ExecutableElement methodDoc) {
		return hasAnnotation(methodDoc, _overridesAnnotation);
	}

	/**
	 * Whether the {@link Deprecated} annotation is present.
	 */
	public boolean hasDeprecatedAnnotation(Element methodDoc) {
		return hasAnnotation(methodDoc, _deprecatedAnnotation);
	}

	/**
	 * Whether the {@value #IN_APP_ANNOTATION} annotation is present.
	 */
	public boolean hasInAppAnnotation(Element elem) {
		return hasAnnotation(elem, _inAppAnnotation);
	}

	/**
	 * Whether the given parameter of a TL-Script function receives the context of the call
	 * ({@value #EVAL_CONTEXT_TYPE}) or its source ({@value #CALL_SOURCE_TYPE}) instead of an argument of
	 * the script.
	 */
	public boolean isScriptContext(VariableElement parameter) {
		TypeMirror type = parameter.asType();
		return _scriptContextTypes.stream().anyMatch(t -> t != null && _types.isSameType(t, type));
	}

	/**
	 * Whether the {@value #USES_SECURITY_ANNOTATION} annotation is present.
	 * 
	 * <p>
	 * A TL-Script function parameter with this annotation is not a script argument.
	 * </p>
	 */
	public boolean hasUsesSecurityAnnotation(Element elem) {
		return hasAnnotation(elem, _usesSecurityAnnotation);
	}

	/**
	 * Whether the {@value #ABSTRACT_ANNOTATION} annotation is present.
	 */
	public boolean hasAbstractAnnotation(Element elem) {
		return hasAnnotation(elem, _abstractAnnotation);
	}

	/**
	 * Whether the {@value #EXTERNAL_ANNOTATION} annotation is present.
	 */
	public boolean hasExternalAnnotation(Element elem) {
		return hasAnnotation(elem, _externalAnnotation);
	}

	/**
	 * Whether the {@value #FACTORY_ANNOTATION} annotation is present.
	 */
	public boolean hasFactoryAnnotation(Element elem) {
		return hasAnnotation(elem, _factoryAnnotation);
	}

	/**
	 * Whether the {@value #NO_SCRIPT_IMPLEMENTATION_ANNOTATION} annotation is present.
	 */
	public boolean hasNoScriptImplementationAnnotation(Element elem) {
		return hasAnnotation(elem, _noScriptImplementationAnnotation);
	}

	/**
	 * Whether the {@value #SCRIPT_HIDDEN_ANNOTATION} annotation is present.
	 */
	public boolean hasScriptHiddenAnnotation(Element elem) {
		return hasAnnotation(elem, _scriptHiddenAnnotation);
	}

	/**
	 * Whether the {@value #KEY_ANNOTATION} annotation is present.
	 */
	public boolean hasKeyAnnotation(Element elem) {
		return hasAnnotation(elem, _keyAnnotation);
	}

	/**
	 * Whether the {@value #FORMAT_ANNOTATION} annotation is present.
	 */
	public boolean hasFormatAnnotation(Element elem) {
		return hasAnnotation(elem, _formatAnnotation);
	}

	/**
	 * Whether the {@value #INSTANCE_FORMAT_ANNOTATION} annotation is present.
	 */
	public boolean hasInstanceFormatAnnotation(Element elem) {
		return hasAnnotation(elem, _instanceFormatAnnotation);
	}

	/**
	 * Whether one of the value binding annotations {@value #BINDING_ANNOTATION},
	 * {@value #LIST_BINDING_ANNOTATION} or {@value #MAP_BINDING_ANNOTATION} is present.
	 */
	public boolean hasBindingAnnotation(Element elem) {
		return hasAnyAnnotation(elem, _bindingAnnotations);
	}

	/**
	 * Whether one of the annotations {@value #DERIVED_ANNOTATION},
	 * {@value #DERIVED_REF_ANNOTATION} or {@value #CONTAINER_ANNOTATION} is present, which make a
	 * property derived.
	 */
	public boolean hasDerivedAnnotation(Element elem) {
		return hasAnyAnnotation(elem, _derivedAnnotations);
	}

	private boolean hasAnyAnnotation(Element elem, List<TypeMirror> annotations) {
		for (TypeMirror annotation : annotations) {
			if (hasAnnotation(elem, annotation)) {
				return true;
			}
		}
		return false;
	}

	private boolean hasAnnotation(Element doc, TypeMirror requiredAnnotation) {
		return getAnnotation(doc, requiredAnnotation) != null;
	}

	private AnnotationMirror getAnnotation(Element doc, TypeMirror requiredAnnotation) {
		if (requiredAnnotation == null) {
			return null;
		}
		for (AnnotationMirror annotation : doc.getAnnotationMirrors()) {
			if (_types.isSameType(annotation.getAnnotationType(), requiredAnnotation)) {
				return annotation;
			}
		}

		return null;
	}

}

