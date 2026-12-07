package metaconfig

package object sconfig {
  @deprecated("import metaconfig.SConfigImplicits._", ">0.18.8")
  val sConfigMetaconfigParser: MetaconfigParser = SConfigImplicits.sConfigParser

  @deprecated("import metaconfig.SConfigImplicits._", ">0.18.8")
  implicit def sConfigMetaconfigParserDeprecated(implicit
      notImported: internal.NotGiven[SConfigImplicitsImport],
  ): MetaconfigParser = SConfigImplicits.sConfigParser
}
