package metaconfig.sconfig

/** The deprecated implicit does not apply where `metaconfig.SConfigImplicits._`
  * is imported.
  */
final class SConfigImplicitsImport private ()

object SConfigImplicitsImport {
  private[metaconfig] val instance = new SConfigImplicitsImport
}
