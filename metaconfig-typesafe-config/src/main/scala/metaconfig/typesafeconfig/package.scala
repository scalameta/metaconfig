package metaconfig

package object typesafeconfig {
  @deprecated("import metaconfig.TypesafeConfigImplicits._", ">0.18.8")
  val typesafeConfigMetaconfigParser: MetaconfigParser =
    TypesafeConfigImplicits.typesafeConfigParser

  @deprecated("import metaconfig.TypesafeConfigImplicits._", ">0.18.8")
  implicit def typesafeConfigMetaconfigParserDeprecated(implicit
      notImported: internal.NotGiven[TypesafeConfigImplicitsImport],
  ): MetaconfigParser = TypesafeConfigImplicits.typesafeConfigParser
}
