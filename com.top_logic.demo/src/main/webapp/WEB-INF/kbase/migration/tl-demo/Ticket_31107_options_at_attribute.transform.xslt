<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the options and filters that tl-demo defines by name by a TL-Script in the annotations of
	the stored model (Ticket #31107).

	The column contains neither the name nor the type of the changed attribute. Therefore, the script
	offers the objects of the type that the named filter accepts.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/named-options.import.xslt"/>

	<xsl:template match="options"
		mode="function"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='Siblings'">
				<xsl:text>x -&gt; $x.get(`tl.element:StructuredElement#parent`).get(`tl.element:StructuredElementContainer#children`).filter(s -&gt; $s != $x)</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="function"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='HasEvenNumberInName' or $reference='com.top_logic.demo.model.types.util.HasEvenNumberFilter'">
				<xsl:text>// All objects with an even number in their name
x -&gt; {
    even = regex("[02468]([^0-9]|$)");
    all(`DemoTypes:DemoTypes.All`)
        .filter(o -&gt; $even.regexSearch($o.get(`DemoTypes:DemoTypes.All#name`)))
}</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='IsAssignable'">
				<xsl:text>x -&gt; all(`DemoTypes:C`).filter(o -&gt; $o.get(`DemoTypes:DemoTypes.C.All#isAssignable`))</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='ChildOfDependency1' or $reference='com.top_logic.demo.model.types.util.ChildOfDependency1Filter'">
				<xsl:text>// All objects of type C at or below the object selected in dependency1
x -&gt; {
    ancestor = $x.get(`DemoTypes:DemoTypes.A#dependency1`);
    all(`DemoTypes:C`)
        .filter(c -&gt; $c.recursion(n -&gt; $n.get(`tl.element:StructuredElement#parent`)).containsElement($ancestor))
}</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>

	<xsl:template match="constraint"
		mode="condition"
	>
		<xsl:param name="reference"/>
		<xsl:choose>
			<xsl:when test="$reference='HasEvenNumberInName' or $reference='com.top_logic.demo.model.types.util.HasEvenNumberFilter'">
				<xsl:text>$option.instanceOf(`DemoTypes:DemoTypes.All`) &amp;&amp; regex("[02468]([^0-9]|$)").regexSearch($option.get(`DemoTypes:DemoTypes.All#name`))</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='IsAssignable'">
				<xsl:text>$option.get(`DemoTypes:DemoTypes.C.All#isAssignable`)</xsl:text>
			</xsl:when>
			<xsl:when test="$reference='ChildOfDependency1' or $reference='com.top_logic.demo.model.types.util.ChildOfDependency1Filter'">
				<xsl:text>$option.recursion(node -&gt; $node.get(`tl.element:StructuredElement#parent`)).containsElement($x.get(`DemoTypes:DemoTypes.A#dependency1`))</xsl:text>
			</xsl:when>
		</xsl:choose>
	</xsl:template>
</xsl:stylesheet>
