<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the modules of tl-demo by
	a TL-Script in the stored model (Ticket #31106).

	A step of the navigation reads an attribute by its name, whatever the type of the object is. The
	column contains neither the name nor the type of the changed attribute. Therefore, a script looks
	up the attribute by its name in the type of the object.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/derived-storage.import.xslt"/>

	<!-- Names of the attributes of "DemoTypes:DemoTypes.A" that a part of an object takes from its parent. -->
	<xsl:variable name="parentAttributes"
		select="' account binary boolean booleanMandatory booleanNullable booleanRadio booleanRadioMandatory booleanRadioNullable booleanSelect booleanSelectMandatory booleanSelectNullable booleanWithAttributeSecurity checklist checklistMulti checklistSingle classificationMulti classificationMultiDropdown classificationSingle classificationSinglePopup classificationUnorderedMulti classificationUnorderedMultiDropdown classificationUnorderedMultiRadio classificationUnorderedMultiRadioInline classificationUnorderedSingle classificationUnorderedSinglePopup classificationUnorderedSingleRadio classificationUnorderedSingleRadioInline collection comments complexCountry complexLanguage complexUnit contact createdBy createdDate date date2 dateTime document encryptedLong float floatConstraint floatDefault floatPercent gallery historicWrapper html i18NHTMLNormal i18NStringMultiLine i18NStringNormal i18NStringShortLength inlineReference intConstraint list long longConstraint modifiedBy modifiedDate person priorityTable responsible singleStructure string stringHidden stringLengthConstraint stringSet stringWithAttributeSecurity structure text time typedSetOrdered typedSetUnordered typedWrapper typedWrapperC typedWrapperFiltered typedWrapperGenerated untypedWrapper webFolder '"
	/>

	<xsl:template match="storage-algorithm"
		mode="replacement"
	>
		<xsl:param name="computation"/>
		<xsl:variable name="parentAttribute">
			<xsl:choose>
				<xsl:when test="starts-with($computation, 'parent()/(DemoTypes:DemoTypes.A)/')">
					<xsl:value-of select="substring-after($computation, 'parent()/(DemoTypes:DemoTypes.A)/')"/>
				</xsl:when>
				<xsl:when test="starts-with($computation, 'parent()/')">
					<xsl:value-of select="substring-after($computation, 'parent()/')"/>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:variable name="query">
			<xsl:choose>
				<xsl:when test="$parentAttribute != '' and contains($parentAttributes, concat(' ', $parentAttribute, ' '))">
					<xsl:text>x -&gt; {c = $x.container(); </xsl:text>
					<xsl:choose>
						<xsl:when test="starts-with($computation, 'parent()/(')">
							<xsl:text>$c.instanceOf(`DemoTypes:DemoTypes.A`) ? $c.get($c.type().attribute("</xsl:text>
							<xsl:value-of select="$parentAttribute"/>
							<xsl:text>")) : null}</xsl:text>
						</xsl:when>
						<xsl:otherwise>
							<xsl:text>$c.get($c.type().attribute("</xsl:text>
							<xsl:value-of select="$parentAttribute"/>
							<xsl:text>"))}</xsl:text>
						</xsl:otherwise>
					</xsl:choose>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tCreator()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getCreator()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tCreator()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getCreator()' or $computation='com.top_logic.demo.model.plain.wrap.A#tCreator()' or $computation='com.top_logic.demo.model.plain.wrap.A#getCreator()'">
					<xsl:text>x -&gt; $x.createRevision().get(`tl.core:Revision#author`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tCreationDate()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getCreated()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tCreationDate()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getCreated()' or $computation='com.top_logic.demo.model.plain.wrap.A#tCreationDate()' or $computation='com.top_logic.demo.model.plain.wrap.A#getCreated()'">
					<xsl:text>x -&gt; $x.createRevision().get(`tl.core:Revision#date`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tLastModifier()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getModifier()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tLastModifier()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getModifier()' or $computation='com.top_logic.demo.model.plain.wrap.A#tLastModifier()' or $computation='com.top_logic.demo.model.plain.wrap.A#getModifier()'">
					<xsl:text>x -&gt; $x.modifiedRevision().get(`tl.core:Revision#author`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tLastModificationDate()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getModified()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tLastModificationDate()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getModified()' or $computation='com.top_logic.demo.model.plain.wrap.A#tLastModificationDate()' or $computation='com.top_logic.demo.model.plain.wrap.A#getModified()'">
					<xsl:text>x -&gt; $x.modifiedRevision().get(`tl.core:Revision#date`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='override'">
					<xsl:text>x -&gt; $x.get($x.type().attribute("override"))</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='self()'">
					<xsl:text>x -&gt; $x</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$computation='-DemoTypes:DemoTypes.A#structure' or $computation='-DemoTypes:DemoTypes.A#typedWrapperC' or $computation='-DemoPlain:DemoPlain.A#typedWrapper'">
				<!--
					The processors of the migration remove the script from the inverse references: Without a
					storage algorithm, they have the same value.
				-->
				<storage-algorithm>
					<query expr="x -&gt; $x.referers(`{substring-after($computation, '-')}`)"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:when test="$query != ''">
				<storage-algorithm>
					<query expr="{$query}"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:otherwise>
				<xsl:apply-imports/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>

	<!-- An annotation "folder" has precedence over the option of the storage algorithm. -->
	<xsl:template match="storage-algorithm[document-storage/@folder-path='webFolder']">
		<xsl:if test="document-storage[@*[name()!='folder-path'] or *[not(self::reference-builder[@class='com.top_logic.element.meta.DefaultReferenceBuilder'])]]">
			<storage-algorithm>
				<document-storage>
					<xsl:copy-of select="document-storage/@*[name()!='folder-path']"/>
					<xsl:copy-of select="document-storage/node()"/>
				</document-storage>
			</storage-algorithm>
		</xsl:if>
		<xsl:if test="not(../folder)">
			<folder>
				<value locate-attribute-value="x -&gt; $x.get($x.type().attribute(&quot;webFolder&quot;))"
					without-security="true"
				/>
			</folder>
		</xsl:if>
	</xsl:template>
</xsl:stylesheet>
