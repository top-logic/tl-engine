import { styleTags, tags as t } from 'tl-code-editor';

/** The highlighting of the nodes of tlscript.grammar. */
export const highlighting = styleTags({
  Number: t.number,
  String: t.string,
  Boolean: t.bool,
  Null: t.null,
  Variable: t.variableName,
  ModelConstant: t.typeName,
  ResourceKey: t.special(t.string),
  LanguageTag: t.annotation,
  LineComment: t.lineComment,
  BlockComment: t.blockComment,
  Identifier: t.variableName,
  'FunctionCall/Identifier': t.function(t.variableName),
  'MethodCall/Identifier ChainCall/Identifier': t.function(t.propertyName),
  Arrow: t.punctuation,
  'OrOp AndOp NotOp': t.logicOperator,
  CompareOp: t.compareOperator,
  'Plus Minus MultiplicativeOp': t.arithmeticOperator,
  'switch default tuple': t.keyword,
  'HtmlStart HtmlStop': t.processingInstruction,
  'StartTag EndTag TagEnd EmptyTagEnd ScriptTagStart ScriptTagEnd': t.tagName,
  AttributeName: t.attributeName,
  AttributeText: t.attributeValue,
  HtmlText: t.content,
  'XmlComment JspComment': t.blockComment,
});
