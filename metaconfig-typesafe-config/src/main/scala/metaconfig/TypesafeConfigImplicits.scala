package metaconfig

object TypesafeConfigImplicits {
  implicit val typesafeConfigParser: MetaconfigParser = Hocon
  implicit val typesafeConfigImplicitsImport
      : typesafeconfig.TypesafeConfigImplicitsImport =
    typesafeconfig.TypesafeConfigImplicitsImport.instance
}
