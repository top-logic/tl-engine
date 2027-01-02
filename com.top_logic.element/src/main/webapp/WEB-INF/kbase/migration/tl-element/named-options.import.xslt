<?xml version="1.0" encoding="utf-8" ?>

<!--
	Common part of the transformations that replace references to named options and to named filters
	(the annotation "constraint") in the annotations of the stored model (Ticket #31107).

	The annotation "constraint" filters the options of an attribute. It is not the annotation
	"constraints", which checks the value of an attribute.

	An importing transformation declares templates for the elements "options" and "constraint" in the
	modes below. Each of them gets the name of the reference or the name of the implementation class in
	the parameter "reference" and creates a text, or nothing, if it does not know the reference:

	* "options", mode "generator": The name of the class generating the options.
	* "options", mode "function": The TL-Script computing the options of an object.
	* "options", mode "drop": A non-empty text, if the attribute needs no options of its own.
	* "constraint", mode "function": The TL-Script computing all objects the filter accepts.
	* "constraint", mode "condition": A condition in TL-Script on the option "$option".

	An annotation with an unknown reference is kept.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:output omit-xml-declaration="yes"/>

	<xsl:variable name="emptyGenerator"
		select="'com.top_logic.element.meta.kbbased.filtergen.EmptyGenerator'"
	/>

	<xsl:template match="annotations/options">
		<xsl:variable name="reference">
			<xsl:apply-templates select="."
				mode="reference"
			/>
		</xsl:variable>
		<xsl:variable name="drop">
			<xsl:apply-templates select="."
				mode="drop"
			>
				<xsl:with-param name="reference"
					select="string($reference)"
				/>
			</xsl:apply-templates>
		</xsl:variable>
		<xsl:variable name="generator">
			<xsl:apply-templates select="."
				mode="generator"
			>
				<xsl:with-param name="reference"
					select="string($reference)"
				/>
			</xsl:apply-templates>
		</xsl:variable>
		<xsl:variable name="function">
			<xsl:apply-templates select="."
				mode="options-function"
			/>
		</xsl:variable>
		<xsl:variable name="condition">
			<xsl:apply-templates select="../constraint"
				mode="options-condition"
			/>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$drop != ''"/>
			<xsl:when test="$generator != ''">
				<options>
					<generator class="{$generator}"/>
				</options>
			</xsl:when>
			<xsl:when test="$function != '' and $condition != ''">
				<options>
					<options-by-expression>
						<xsl:copy-of select="options-by-expression/@*[name() != 'function']"/>
						<function>
							<xsl:text>x -&gt; {&#10;    options = </xsl:text>
							<xsl:value-of select="$function"/>
							<xsl:text>&#10;    ;&#10;    $options($x).filter(option -&gt; </xsl:text>
							<xsl:value-of select="$condition"/>
							<xsl:text>)&#10;}</xsl:text>
						</function>
						<xsl:copy-of select="options-by-expression/*[not(self::function)]"/>
					</options-by-expression>
				</options>
			</xsl:when>
			<xsl:when test="$function != '' and not(options-by-expression)">
				<xsl:call-template name="options-by-expression">
					<xsl:with-param name="function"
						select="string($function)"
					/>
				</xsl:call-template>
			</xsl:when>
			<xsl:otherwise>
				<xsl:copy-of select="."/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="annotations/constraint">
		<xsl:variable name="condition">
			<xsl:apply-templates select="."
				mode="options-condition"
			/>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="../options">
				<xsl:variable name="reference">
					<xsl:apply-templates select="../options"
						mode="reference"
					/>
				</xsl:variable>
				<xsl:variable name="generator">
					<xsl:apply-templates select="../options"
						mode="generator"
					>
						<xsl:with-param name="reference"
							select="string($reference)"
						/>
					</xsl:apply-templates>
				</xsl:variable>
				<xsl:variable name="options">
					<xsl:apply-templates select="../options"
						mode="options-function"
					/>
				</xsl:variable>
				<xsl:choose>
					<!-- There is nothing to filter. -->
					<xsl:when test="$reference = $emptyGenerator or $generator = $emptyGenerator"/>
					<!-- The condition is part of the options. -->
					<xsl:when test="$condition != '' and $options != ''"/>
					<xsl:otherwise>
						<xsl:copy-of select="."/>
					</xsl:otherwise>
				</xsl:choose>
			</xsl:when>
			<xsl:otherwise>
				<xsl:variable name="reference">
					<xsl:apply-templates select="."
						mode="reference"
					/>
				</xsl:variable>
				<xsl:variable name="function">
					<xsl:apply-templates select="."
						mode="function"
					>
						<xsl:with-param name="reference"
							select="string($reference)"
						/>
					</xsl:apply-templates>
				</xsl:variable>
				<xsl:choose>
					<xsl:when test="$function != ''">
						<xsl:call-template name="options-by-expression">
							<xsl:with-param name="function"
								select="string($function)"
							/>
						</xsl:call-template>
					</xsl:when>
					<xsl:otherwise>
						<xsl:copy-of select="."/>
					</xsl:otherwise>
				</xsl:choose>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<!-- The annotation "options" with the given script. An attribute value cannot contain line breaks. -->
	<xsl:template name="options-by-expression">
		<xsl:param name="function"/>
		<options>
			<xsl:choose>
				<xsl:when test="contains($function, '&#10;')">
					<options-by-expression>
						<function>
							<xsl:value-of select="$function"/>
						</function>
					</options-by-expression>
				</xsl:when>
				<xsl:otherwise>
					<options-by-expression function="{$function}"/>
				</xsl:otherwise>
			</xsl:choose>
		</options>
	</xsl:template>

	<!-- The name of a reference, or the implementation class. -->
	<xsl:template match="options | constraint"
		mode="reference"
	>
		<xsl:variable name="implementation"
			select="*[1]"
		/>
		<xsl:choose>
			<xsl:when test="$implementation/self::config-reference or $implementation/@class='com.top_logic.element.meta.kbbased.NamedOptions' or $implementation/@class='com.top_logic.element.meta.kbbased.NamedConstraint'">
				<xsl:value-of select="$implementation/@name"/>
			</xsl:when>
			<xsl:otherwise>
				<xsl:value-of select="$implementation/@class"/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<!-- The script computing the options, either stated at the attribute, or known for the reference. -->
	<xsl:template match="options"
		mode="options-function"
	>
		<xsl:choose>
			<xsl:when test="options-by-expression/@function">
				<xsl:value-of select="options-by-expression/@function"/>
			</xsl:when>
			<xsl:when test="options-by-expression/function">
				<xsl:value-of select="options-by-expression/function"/>
			</xsl:when>
			<xsl:otherwise>
				<xsl:variable name="reference">
					<xsl:apply-templates select="."
						mode="reference"
					/>
				</xsl:variable>
				<xsl:apply-templates select="."
					mode="function"
				>
					<xsl:with-param name="reference"
						select="string($reference)"
					/>
				</xsl:apply-templates>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="options-condition"
	>
		<xsl:variable name="reference">
			<xsl:apply-templates select="."
				mode="reference"
			/>
		</xsl:variable>
		<xsl:apply-templates select="."
			mode="condition"
		>
			<xsl:with-param name="reference"
				select="string($reference)"
			/>
		</xsl:apply-templates>
	</xsl:template>

	<xsl:template match="options"
		mode="drop"
	/>

	<xsl:template match="options"
		mode="generator"
	/>

	<xsl:template match="options | constraint"
		mode="function"
	/>

	<xsl:template match="constraint"
		mode="condition"
	/>

	<!-- standard copy template -->
	<xsl:template match="@*|node()">
		<xsl:copy>
			<xsl:apply-templates select="@*"/>
			<xsl:apply-templates/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>
