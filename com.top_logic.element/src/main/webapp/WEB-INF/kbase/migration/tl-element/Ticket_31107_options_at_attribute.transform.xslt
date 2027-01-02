<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the options and filters that tl-element defines by name by the implementation class or by
	a TL-Script, and the name of the annotation class "ConfigType" in the annotations of the stored
	model (Ticket #31107).
-->
<xsl:stylesheet
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/named-options.import.xslt"/>

	<xsl:template match="options"
		mode="generator"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='supportedLocales'">
				<xsl:text>com.top_logic.element.meta.kbbased.filtergen.SupportedLocalesGenerator</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='empty'">
				<xsl:text>com.top_logic.element.meta.kbbased.filtergen.EmptyGenerator</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<!-- Without options, the attribute offers the classifiers of its enumeration. -->
	<xsl:template match="options"
		mode="drop"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="starts-with($reference, 'classification(')">
				<xsl:text>classification</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="function"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='Mandator' or $reference='com.top_logic.element.structured.util.MandatorFilter'">
				<xsl:text>x -&gt; all(`mandatorStructure:Mandator.all`)</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="condition"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='Mandator' or $reference='com.top_logic.element.structured.util.MandatorFilter'">
				<xsl:text>$option.instanceOf(`mandatorStructure:Mandator.all`)</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="@config:interface[.='com.top_logic.element.config.annotation.ConfigType']">
		<xsl:attribute name="config:interface">com.top_logic.model.annotate.ConfigType</xsl:attribute>
	</xsl:template>
</xsl:stylesheet>
