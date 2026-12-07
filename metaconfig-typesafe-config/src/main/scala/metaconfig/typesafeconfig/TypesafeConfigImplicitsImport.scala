package metaconfig.typesafeconfig

/** The deprecated implicit does not apply where
  * `metaconfig.TypesafeConfigImplicits._` is imported.
  */
final class TypesafeConfigImplicitsImport private ()

object TypesafeConfigImplicitsImport {
  private[metaconfig] val instance = new TypesafeConfigImplicitsImport
}
