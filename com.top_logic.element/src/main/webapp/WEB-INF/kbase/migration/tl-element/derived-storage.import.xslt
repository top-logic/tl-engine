<?xml version="1.0" encoding="utf-8" ?>

<!--
	Common part of the transformations that replace the computation of an attribute through a sequence
	of navigation steps (the tag "derived-storage" or the class "DerivedStorage") by a storage class or
	a TL-Script (Ticket #31106).

	An importing transformation declares a template for "storage-algorithm" in the mode "replacement".
	The template gets the computation as text in the parameter "computation" and creates the
	"storage-algorithm" to use instead, or nothing, if the attribute has no storage algorithm of its own.
	For all other computations, it calls "xsl:apply-imports", which keeps the storage algorithm.

	The text of a computation has the steps separated by "/":
	
	* "my.package.MyClass#myMethod()": Call of a method.
	* "name": Value of an attribute.
	* "-module:Type#name": All objects whose attribute refers to the object.
	* "(module:Type)": Cast to a type.
	* "name()": A named step such as "parent()" and "self()".
	* "chain()": The sequence without steps.
	* The tag name for any other step.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:output omit-xml-declaration="yes"/>

	<xsl:template match="storage-algorithm[derived-storage or *[@class='com.top_logic.element.meta.kbbased.storage.DerivedStorage']]">
		<xsl:variable name="computation">
			<xsl:apply-templates select="*"
				mode="computation"
			/>
		</xsl:variable>
		<xsl:apply-templates select="."
			mode="replacement"
		>
			<xsl:with-param name="computation"
				select="string($computation)"
			/>
		</xsl:apply-templates>
	</xsl:template>

	<xsl:template match="storage-algorithm"
		mode="replacement"
	>
		<xsl:copy-of select="."/>
	</xsl:template>

	<xsl:template match="*"
		mode="computation"
	>
		<xsl:choose>
			<xsl:when test="@expr">
				<xsl:value-of select="translate(@expr, ' &#9;&#10;&#13;', '')"/>
			</xsl:when>
			<xsl:when test="@method">
				<xsl:value-of select="@method"/>
			</xsl:when>
			<xsl:when test="@attribute">
				<xsl:value-of select="@attribute"/>
			</xsl:when>
			<xsl:when test="@type and @attribute-name">
				<xsl:value-of select="concat('-', @type, '#', @attribute-name)"/>
			</xsl:when>
			<xsl:when test="@type">
				<xsl:value-of select="concat('(', @type, ')')"/>
			</xsl:when>
			<xsl:when test="@name">
				<xsl:value-of select="concat(@name, '(', @spec, ')')"/>
			</xsl:when>
			<xsl:when test="*">
				<xsl:for-each select="*">
					<xsl:if test="position() &gt; 1">
						<xsl:text>/</xsl:text>
					</xsl:if>
					<xsl:apply-templates select="."
						mode="computation"
					/>
				</xsl:for-each>
			</xsl:when>
			<xsl:when test="self::chain or @class='com.top_logic.element.meta.expr.internal.Chain'">
				<xsl:text>chain()</xsl:text>
			</xsl:when>
			<xsl:otherwise>
				<xsl:value-of select="name()"/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<!-- standard copy template -->
	<xsl:template match="@*|node()">
		<xsl:copy>
			<xsl:apply-templates select="@*"/>
			<xsl:apply-templates/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>
