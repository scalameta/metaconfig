// scalafmt: { maxColumn = 100 }

addSbtPlugin("ch.epfl.scala" % "sbt-scalafix" % "0.14.10")

addSbtPlugin("com.github.sbt" % "sbt-native-packager" % "1.13.0")
addSbtPlugin("com.github.sbt" % "sbt-ci-release" % "1.12.1")
addSbtPlugin("com.github.sbt" % "sbt-matrix-sources" % "0.2.1")

addSbtPlugin("com.typesafe" % "sbt-mima-plugin" % "1.2.1")

addSbtPlugin("org.scalameta" % "sbt-mdoc" % "2.10.0")
addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.23.0")
addSbtPlugin("org.scala-native" % "sbt-scala-native" % "0.5.13")

scalacOptions ++= Seq("-deprecation", "-Werror")
