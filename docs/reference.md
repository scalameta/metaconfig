---
id: reference
title: Reference
---

Metaconfig is a library to read HOCON configuration into Scala case classes. Key
features of Metaconfig include

- helpful error messages on common mistakes like typos or type mismatch
  (expected string, obtained int)
- configurable, semi-automatic derivation of decoders, with support for
  deprecating setting options
- cross-platform, supports JS/JVM. Native support is on the roadmap

The target use-case for metaconfig is tool maintainers who support HOCON
configuration in their tool. Metaconfig is used by scalafmt to read
`.scalafmt.conf` and scalafix to read `.scalafix.conf`. With metaconfig, tool
maintainers should be able to safely evolve their configuration (deprecate old
fields, add new fields) without breaking existing configuration files. Users
should get helpful error messages when they mistype a setting name.

There are alternatives to metaconfig that you might want to give a try first

- https://github.com/circe/circe-config
- https://github.com/pureconfig/pureconfig

## Getting started

```scala
libraryDependencies += "org.scalameta" %% "metaconfig-core" % "@VERSION@"

// Use https://github.com/lightbend/config to parse HOCON
libraryDependencies += "org.scalameta" %% "metaconfig-typesafe-config" % "@VERSION@"
```

Use this import to access the metaconfig API

```scala mdoc:silent
import metaconfig._
```

All of the following code examples assume that you have `import metaconfig._` in
scope.

## Conf

`Conf` is a JSON-like data structure that is the foundation of metaconfig.

```scala mdoc
val string = Conf.fromString("string")
val int = Conf.fromInt(42)
Conf.fromList(int :: string :: Nil)
Conf.fromMap(Map("a" -> string, "b" -> int))
```

## Conf.parse

You need an implicit `MetaconfigParser` to convert HOCON into `Conf`. Assuming
you depend on the `metaconfig-typesafe-config` module,

```scala mdoc
import metaconfig.TypesafeConfigImplicits._
Conf.parseString("""
a.b.c = 2
a.d = [ 1, 2, 3 ]
reference = ${a}
""")
Conf.parseFile(new java.io.File(".scalafmt.conf"))
```

Note. The example above is JVM-only. For a Scala.js alternative, depend on the
`metaconfig-sconfig` module and replace `metaconfig.TypesafeConfigImplicits` with

```scala
import metaconfig.SConfigImplicits._
```

## Conf.printHocon

It's possible to print `Conf` as
[HOCON](https://github.com/lightbend/config/blob/main/HOCON.md).

```scala mdoc
Conf.printHocon(Conf.Obj(
  "a" -> Conf.Obj(
    "b" -> Conf.Str("3"),
    "c" -> Conf.Num(1),
    "d" -> Conf.Lst(
      Conf.Null(),
      Conf.Bool(true)
))))
```

The printer is tested against the roundtrip property

```
parse(print(conf)) == conf
```

so it should be safe to parse the output from the printer.

## Conf.patch

Imagine the scenario

- your application has many configuration options with default values,
- you have a custom configuration object that overrides only a few specific
  fields.
- you want to pretty-print the minimal HOCON configuration to obtain that custom
  configuration

Use `Conf.patch` compute a minimal `Conf` to go from an original `Conf` to a
revised `Conf`.

```scala mdoc
val original = Conf.Obj(
  "a" -> Conf.Obj(
    "b" -> Conf.Str("c"),
    "d" -> Conf.Str("e")
  ),
  "f" -> Conf.Bool(true)
)
val revised = Conf.Obj(
  "a" -> Conf.Obj(
    "b" -> Conf.Str("c"),
    "d" -> Conf.Str("ee") // <-- only overridden setting
  ),
  "f" -> Conf.Bool(true)
)
val patch = Conf.patch(original, revised)
Conf.printHocon(patch)
val revised2 = Conf.applyPatch(original, patch)
assert(revised == revised2)
```

The `patch` operation is tested against the property

```
applyPatch(original, revised) == applyPatch(original, patch(original, revised))
```

## ConfDecoder

To convert `Conf` into higher-level data structures you need a `ConfDecoder[T]`
instance. Convert a partial function from `Conf` to your target type using
`ConfDecoder.fromPartial[T]`.

```scala mdoc:silent
val number2 = ConfDecoder.fromPartial[Int]("String") {
    case Conf.Str("2") => Configured.Ok(2)
}
```

```scala mdoc
number2.read(Conf.fromString("2"))
number2.read(Conf.fromInt(2))
```

Convert a regular function from `Conf` to your target type using
`ConfDecoder.from[T]`.

```scala mdoc:silent
case class User(name: String, age: Int)
val decoder = ConfDecoder.from[User] { conf =>
  conf.get[String]("name").product(conf.get[Int]("age")).map {
      case (name, age) => User(name, age)
  }
}
```

```scala mdoc
decoder.read(Conf.parseString("""
name = "Susan"
age = 29
"""))
decoder.read(Conf.parseString("""
name = 42
age = "Susan"
"""))
```

You can also use existing decoders to build more complex decoders

```scala mdoc
val fileDecoder = ConfDecoder.stringConfDecoder.flatMap { string =>
  val file = new java.io.File(string)
  if (file.exists()) Configured.ok(file)
  else ConfError.fileDoesNotExist(file).notOk
}
fileDecoder.read(Conf.fromString(".scalafmt.conf"))
fileDecoder.read(Conf.fromString(".foobar"))
```

## ConfDecoderEx and ConfDecoderExT

Similar to `ConfDecoder` but its `read` method takes an initial state as a parameter
rather than as part of the decoder instance definition. `ConfDecoderEx[A]` is an alias
for `ConfDecoderExT[A, A]`.

### Converting with the state

`convert(conf)` returns a section in the current syntax, such as after a
section rename. `convert(state, conf)` returns it as `read(state, conf)` reads
it, for a conversion that depends on the state. Its default calls
`convert(conf)`.

```scala mdoc:silent
val doubled = new ConfDecoderEx[Int] {
  def read(state: Option[Int], conf: Conf): Configured[Int] =
    ConfDecoderEx[Int].read(state, convert(state, conf))
  override def convert(conf: Conf): Conf = convert(None, conf)
  override def convert(state: Option[Int], conf: Conf): Conf = conf match {
    case Conf.Str("double") => Conf.Num(2 * state.getOrElse(1))
    case _ => conf
  }
}
```

```scala mdoc
doubled.convert(Some(21), Conf.Str("double"))
doubled.read(Some(21), Conf.Str("double"))
```

Derived decoders and combinators pass on the state that their `read` passes. A
decoder that wraps another overrides both `convert` methods, passes on the state
that its `read` passes, and defines `convert(conf)` as `convert(None, conf)`.

### Decoding collections

If a decoder for type `T` is defined, the package defines implicits to derive
decoders for `Option[T]`, `Seq[T]` and `Map[String, T]`.

There's also a special for _extending_ collections rather than redefining them
(works only for `ConfDecoderEx`, not the original `ConfDecoder`):
```
// sets list
a = [ ... ]
// sets map
a = {
  b { ... }
  c { ... }
}

// extends list
a = {
  // must be the only key
  "+" = [ ... ]
}
// extends map
a = {
  // must be the only key
  "+" = {
    d { ... }
  }
}
```

### Presets

`withPresets(key)(presets)` lets a section start from a named value. If the
section holds `key`, the rest of the section reads over the preset for its
value, in place of the state. `withPresetsConverted` also takes a conversion
of the value, for aliases of a preset name.

```scala mdoc:silent
case class Margins(left: Int = 0, right: Int = 0)
implicit val marginsSurface: generic.Surface[Margins] = generic.deriveSurface
val marginsDecoder = generic.deriveDecoderEx(Margins()).noTypos
  .withPresets("preset") { case Conf.Str("wide") => Margins(10, 10) }
```

```scala mdoc
marginsDecoder.read(
  Some(Margins(1, 1)),
  Conf.Obj("preset" -> Conf.Str("wide"), "left" -> Conf.Num(5))
)
marginsDecoder.read(None, Conf.Str("wide"))
marginsDecoder.read(None, Conf.Obj("preset" -> Conf.Str("narrow")))
```

`withStatePresets(key)(presets)` also passes the state to `presets`, for a
preset that keeps some settings of the state.

```scala mdoc:silent
val sameLeftDecoder = generic.deriveDecoderEx(Margins()).noTypos
  .withStatePresets("preset") { case (state, Conf.Str("wide")) =>
    Margins(state.fold(0)(_.left), 10)
  }
```

```scala mdoc
sameLeftDecoder.read(Some(Margins(1, 1)), Conf.Obj("preset" -> Conf.Str("wide")))
```

A preset is written inside its section: HOCON lets a later object replace a
plain value, so a section given as a preset name would lose it. A section
rename that produces `key` goes after `withPresets`; one that works on the rest
of the section goes before it. Of the latter, only a rename that reads the
state depends on its side: before `withPresets`, it sees the section's preset
if the section names one; after it, the state that the decoder receives.

### Overrides

`withOverridesConverted(key)` serves a field `key` that holds sections of the
same config, for the application to read later. `read` keeps the sections as
written. `convert` converts each section with this decoder over the config
that `read` returns, or over the state if that read fails, so the renames and
presets of a section convert as they would at the top.

```scala mdoc:silent
case class Page(width: Int = 80, overrides: Conf.Obj = Conf.Obj.empty)
implicit val pageSurface: generic.Surface[Page] = generic.deriveSurface
val pageDecoder = generic.deriveDecoderEx(Page()).noTypos
  .withSectionRename("grow")("width") { (state, section) =>
    section.field("grow") match {
      case Some(Conf.Num(grow)) => Conf.Num(grow + state.getOrElse(Page()).width)
      case _ => null
    }
  }
  .withOverridesConverted("overrides")
```

```scala mdoc
pageDecoder.convert(
  None,
  Conf.Obj(
    "width" -> Conf.Num(100),
    "overrides" -> Conf.Obj("narrow" -> Conf.Obj("grow" -> Conf.Num(-20)))
  )
)
```

The field holds its sections as raw `Conf`: with a typed field, the derived
decoder would convert each section on its own, without the config that holds
it. Renames and presets go before `withOverridesConverted`, since a wrapper
added after it converts only the top level; `noTypos` goes on either side.

## ConfEncoder

To convert a class instance into `Conf` use `ConfEncoder[T]`. It's possible to
automatically derive a `ConfEncoder[T]` instance for any case class with
`generic.deriveEncoder`.

```scala mdoc
implicit val encoder: ConfEncoder[User] = generic.deriveEncoder[User]

ConfEncoder[User].write(User("John", 42))
```

It's possible to compose `ConfEncoder` instances with `contramap`

```scala mdoc:silent
val ageEncoder = ConfEncoder.IntEncoder.contramap[User](user => user.age)
```

```
ageEncoder.write(User("Ignored", 88))
```

## ConfCodec

It's common to have a class that has both a `ConfDecoder[T]` and
`ConfEncoder[T]` instance. For convenience, it's possible to use the
`ConfCodec[T]` typeclass to wrap an encoder and decoder in one instance.

```scala mdoc:silent
case class Bijective(name: String)
implicit val surface: generic.Surface[Bijective] = generic.deriveSurface[Bijective]
implicit val codec: ConfCodec[Bijective] = generic.deriveCodec[Bijective](new Bijective("default"))
```

```scala mdoc
ConfEncoder[Bijective].write(Bijective("John"))
ConfDecoder[Bijective].read(Conf.Obj("name" -> Conf.Str("Susan")))
```

It's possible to compose `ConfCodec` instances with `bimap`

```scala mdoc:silent
val bijectiveString = ConfCodec.StringCodec.bimap[Bijective](_.name, Bijective(_))
```

```scala mdoc
bijectiveString.write(Bijective("write"))
bijectiveString.read(Conf.Str("write"))
```

## ConfCodecEx and ConfCodecExT

Similar to `ConfCodec` but derives from `ConfDecoderExT` instead of `ConfDecoder`.

## ConfError

`ConfError` is a helper to produce readable and potentially aggregated error
messages.

```scala mdoc
ConfError.message("Not good!")
ConfError.exception(new IllegalArgumentException("Expected String!"), stackSize = 2)
ConfError.typeMismatch("Int", "String", "field")
ConfError.message("Failure 1").combine(ConfError.message("Failure 2"))
```

Metaconfig uses `Input` to represent a source that can be parsed and `Position`
to represent range positions in a given `Input`

```scala mdoc:silent
val input = Input.VirtualFile(
  "foo.scala",
  """
    |object A {
    |  var x
    |}
  """.stripMargin
)
val i = input.text.indexOf('v')
val pos = Position.Range(input, i, i)
```

```scala mdoc
ConfError.parseError(pos, "No var")
```

## Configured

`Configured[T]` is like an `Either[metaconfig.ConfError, T]` which is used
throughout the metaconfig API to either represent a successfully parsed/decoded
value or a failure.

```scala mdoc
Configured.ok("Hello world!")
Configured.ok(List(1, 2))
val error = ConfError.message("Boom!")
val configured = error.notOk
configured.toEither
```

To skip error handling, use the nuclear `.get`

```scala mdoc:crash
configured.get
```

```scala mdoc
Configured.ok(42).get
```

## generic.deriveSurface

To use automatic derivation, you first need a `Surface[T]` typeclass instance

```scala mdoc
import metaconfig.generic._
implicit val userSurface: Surface[User] =
  generic.deriveSurface[User]
```

The surface is used by metaconfig to support configurable decoding such as
alternative fields names. In the future, the plan is to use `Surface[T]` to
automatically generate html/markdown documentation for configuration settings.
For now, you can ignore `Surface[T]` and just consider it as an annoying
requirement from metaconfig.

## generic.deriveDecoder

Writing manual decoder by hand grows tiring quickly. This becomes especially
true when you have documentation to keep up-to-date as well.

```scala mdoc:silent:nest
implicit val decoder: ConfDecoder[User] =
  generic.deriveDecoder[User](User("John", 42)).noTypos
implicit val decoderEx: ConfDecoderEx[User] =
  generic.deriveDecoderEx[User](User("Jane", 24)).noTypos
```

```scala mdoc
ConfDecoder[User].read(Conf.parseString("""
name = Susan
age = 34
"""))
ConfDecoder[User].read(Conf.parseString("""
nam = John
age = 23
"""))
ConfDecoder[User].read(Conf.parseString("""
name = John
age = Old
"""))
ConfDecoderEx[User].read(
  Some(User(name = "Jack", age = 33)),
  Conf.parseString("name = John")
)
ConfDecoderEx[User].read(
  None,
  Conf.parseString("name = John")
)
```

Sometimes automatic derivation fails, for example if your class contains fields
that have no `ConfDecoder` instance

```scala mdoc
import java.io.File
case class Funky(file: File)
implicit val surface = generic.deriveSurface[Funky]
```

This will fail with a fail cryptic compile error

```scala mdoc:fail
implicit val decoder = generic.deriveDecoder[Funky](Funky(new File("")))
```

Observe that the error message is complaining about a missing
`metaconfig.ConfDecoder[java.io.File]` implicit.

### Limitations

The following features are not supported by generic derivation

- derivation for objects, sealed traits or non-case classes, only case classes
  are supported
- parameterized types, it's possible to derive decoders for a concrete
  parameterized type like `Option[Foo]` but note that the type field
  (`Field.tpe`) will be pretty-printed to the generic representation of that
  field: `Option[T].value: T`.

## Renaming settings

As your configuration evolves, you may want to rename or completely redefine
some settings but you have existing users who are using the old name. Below
are some ways to manage these transitions.

### @metaconfig.annotation.SectionRename

This functionality provides a rich way to move or transform settings
across the configuration.

> Since v0.14.0.
>
> These transformations are applied to the `Conf` object before passing it to
> the decoder, in the order in which they are specified.
>
> Do not use [@DeprecatedName](#metaconfigannotationdeprecatedname)
> or [@ExtraName](#metaconfigannotationextraname) on the same section;
> instead, define an additional `SectionRename` for the other aliases.

This can be accomplished in one of two ways:
- via a call to `.withSectionRenames(...)` with explicit rename arguments,
  with each argument either:
  - a tuple with `(old section name, new section name)`, or
  - an explicit `metaconfig.annotation.SectionRename` instance which
    also adds a partial function re-mapping `metaconfig.Conf` value
- via a call to `.detectSectionRenames` when the target type is provided
  with one or more `@SectionRename(...)` annotations
  - using the partial-function argument in this case requires first defining
    it as a static variable (say, in a companion object); as of this writing,
    inlining the function in the annotation leads to typechecker errors in
    the compiler

```scala mdoc:silent:nest
import metaconfig.annotation._

case class Human(
  name: String = "",
  family: Option[Family] = None
)

@SectionRename("wife", "spouse")
case class Family(
  spouse: String = "",
  children: List[String] = Nil
)

object Human {
  /** will parse correctly:
   *  {{{
   *    name = "John Doe"
   *    spouse = "Jane Doe" # maps to `family.spouse = ...`
   *  }}}
   */
  implicit val surface: generic.Surface[Human] =
    generic.deriveSurface[Human]
  implicit val decoder: ConfDecoder[Human] =
    generic.deriveDecoder(Human()).noTypos.withSectionRenames(
      "wife" -> "family.spouse",
      "spouse" -> "family.spouse",
      SectionRename {
        case Conf.Lst(kids) => Conf.Lst(
          kids.zipWithIndex.map {
            case (Conf.Str(kid), idx) =>
              Conf.Str(s"#$idx $kid")
            case (kid, _) => kid
          }
        )
      } ("kids", "family.children") 
    )
}

object Family {
  implicit val surface: generic.Surface[Family] =
    generic.deriveSurface[Family]
  implicit val decoder: ConfDecoder[Family] =
    generic.deriveDecoder[Family](Family()).noTypos.detectSectionRenames
}
```

```scala mdoc
Human.decoder.read(Conf.Obj(
  // this rename takes priority as it comes first
  "spouse" -> Conf.Str("Jane Doe (spouse)"),
  "family" -> Conf.Obj(
    // this rename is ignored as it is applied later in the processing
    "wife" -> Conf.Str("Jane Doe (wife)")
  )
))
Human.decoder.read(Conf.Obj(
  // this rename is ignored as there's a primary parameter defined below
  "spouse" -> Conf.Str("Jane Doe 1"),
  "family" -> Conf.Obj(
    // primary parameter, takes precedence over any renames
    "spouse" -> Conf.Str("Jane Doe 2")
  )
))
Human.decoder.read(Conf.Obj(
  "name" -> Conf.Str("Bob Parr"),
  "wife" -> Conf.Str("Elastigirl"),
  "kids" -> Conf.Lst(
    Conf.Str("Violet"),
    Conf.Str("Dash"),
    Conf.Str("Jack-Jack")
  )
))
```

A `SectionRename` consumes its old key: a later rename of that key sees it only
if the earlier rename left the section as it is, such as a `partial` one whose
conversion does not match. `SectionRename.shared(...)` takes the arguments of
`SectionRename(...)` and leaves the old key for a later rename that also names
it, so that one old key can feed two new ones. If every later rename that names
a shared key leaves the section as it is, the key stays, and `noTypos` reports
it.

#### Renames that read the section and the state

`withSectionRename(oldNames*)(newName)(conv)` renames one or more keys into
one. If the section holds any of `oldNames`, `conv` gets the state and the
whole section, and returns the value of `newName`.

```scala mdoc:silent
case class Box(size: String = "1x1")
implicit val boxSurface: generic.Surface[Box] = generic.deriveSurface
val boxDecoder = generic.deriveDecoderEx(Box()).noTypos
  .withSectionRename("width", "height")("size") { (state, section) =>
    val sides = state.getOrElse(Box()).size.split('x')
    def side(key: String, default: String) = section.field(key) match {
      case Some(Conf.Num(n)) => n.toString
      case _ => default
    }
    Conf.Str(side("width", sides(0)) + "x" + side("height", sides(1)))
  }
```

```scala mdoc
boxDecoder.read(Some(Box("2x3")), Conf.Obj("height" -> Conf.Num(5)))
boxDecoder.convert(Some(Box("2x3")), Conf.Obj("height" -> Conf.Num(5)))
```

- If `conv` returns `null`, the section stays as it is. Otherwise the old keys
  go, and the result merges into the section at `newName`.
- The result wins where the section also holds a value, since `conv` has seen
  the section; a plain rename's value yields to it. An empty object from `conv`
  adds nothing, and one inside its result would delete the section's key at
  that path.
- An old name may be a path; `conv` still gets the whole section.
- The rename joins the decoder's other renames, in the order they were added.
  An old key stays for a later rename that also names it; if that rename leaves
  the section as it is, the key stays, and `noTypos` reports it. With
  `shared = false`, the rename consumes its old keys, and later renames do not
  see them. The flag acts on the earlier rename: a later rename's flag does not
  change what an earlier one leaves.
- A rename added before `withPresets` reads the preset as its state, as the
  rest of the section does; one added after it reads the outer state, and sees
  the preset key in the section.

### @metaconfig.annotation.ExtraName

This provides a simple way to define aliases for the same configuration
section or parameter.

> These alternative aliases are used by the decoder when looking up a field value
> in the provided `Conf` object when there's no value defined for the primary
> field.
>
> Therefore, do not use `@ExtraName` in combination with
> [@SectionRename](#metaconfigannotationsectionrename) above if you wish it to
> take priority over other conflicting renames, as you might end up with part
> of the configuration undetected and unused.
> 
> Instead, use an equivalent `SectionRename(alias, primary)` but make sure to
> prepend it to other `SectionRename(oldFieldName, primary.newFieldName)`
> definitions.

```scala mdoc:silent:nest
import metaconfig.annotation._
case class EvolvingConfig(
    @ExtraName("isValidName")
    isGoodName: Boolean
)
implicit val surface: generic.Surface[EvolvingConfig] =
  generic.deriveSurface[EvolvingConfig]
implicit val decoder: ConfDecoder[EvolvingConfig] =
  generic.deriveDecoder[EvolvingConfig](EvolvingConfig(true)).noTypos
```

```scala mdoc
decoder.read(Conf.Obj("isGoodName" -> Conf.fromBoolean(false)))
decoder.read(Conf.Obj("isValidName" -> Conf.fromBoolean(false)))
```

### @metaconfig.annotation.DeprecatedName

This annotation behaves similarly to [ExtraName](#metaconfigannotationextraname)
but also documents the change for the developers, to prepare them for migration.
The same caveat with respect to [SectionRename](#metaconfigannotationsectionrename)
applies.

```scala mdoc:silent:nest
import metaconfig.annotation._
case class EvolvingConfig(
    @DeprecatedName("goodName", "Use isGoodName instead", "1.0")
    isGoodName: Boolean
)
implicit val surface: generic.Surface[EvolvingConfig] =
  generic.deriveSurface[EvolvingConfig]
implicit val decoder: ConfDecoder[EvolvingConfig] =
  generic.deriveDecoder[EvolvingConfig](EvolvingConfig(true)).noTypos
```

```scala mdoc
decoder.read(Conf.Obj("goodName" -> Conf.fromBoolean(false)))
decoder.read(Conf.Obj("isGoodName" -> Conf.fromBoolean(false)))
decoder.read(Conf.Obj("gooodName" -> Conf.fromBoolean(false)))
```

## Conf.parseCliArgs

Metaconfig can parse command line arguments into a `Conf`.

```scala mdoc:silent:nest
case class App(
  @Description("The directory to output files")
  target: String = "out",
  @Description("Print out debugging diagnostics")
  @ExtraName("v")
  verbose: Boolean = false,
  @Description("The input files for app")
  @ExtraName("remainingArgs")
  files: List[String] = Nil
)
implicit val surface = generic.deriveSurface[App]
implicit val codec = generic.deriveCodec[App](App())
```

```scala mdoc
val conf = Conf.parseCliArgs[App](List(
  "--verbose",
  "--target", "/tmp",
  "input.txt"
))
```

Decode the cli args into `App` like normal

```scala mdoc
val app = decoder.read(conf.get)
```

## Settings.toCliHelp

Generate a --help message with a `Settings[T]`.

```scala mdoc
Settings[App].toCliHelp(default = App())
```

## @Inline

If you have multiple cli apps that all share a base set of fields you can use
`@Inline`.

```scala mdoc:silent:nest
case class Common(
  @Description("The working directory")
  cwd: String = "",
  @Description("The output directory")
  out: String = ""
)
implicit val surface = generic.deriveSurface[Common]
implicit val codec = generic.deriveCodec[Common](Common())

case class AgeApp(
  @Description("The user's age")
  age: Int = 0,
  @Inline
  common: Common = Common()
)
implicit val ageSurface = generic.deriveSurface[AgeApp]
implicit val ageCodec = generic.deriveCodec[AgeApp](AgeApp())

case class NameApp(
  @Description("The user's name")
  name: String = "John",
  @Inline
  common: Common = Common()
)
implicit val nameSurface = generic.deriveSurface[NameApp]
implicit val nameCodec = generic.deriveCodec[NameApp](NameApp())
```

Observe that `NameApp` and `AgeApp` both have an `@Inline common: Common` field.
It is not necessary to prefix cli args with the name of `@Inline` fields. In the
example above, it's possible to pass in `--out target` instead of
`--common.out target` to override the common output directory.

```scala mdoc
Conf.parseCliArgs[NameApp](List("--out", "/tmp", "--cwd", "working-dir"))
val conf = Conf.parseCliArgs[AgeApp](List("--out", "target", "--cwd", "working-dir"))
conf.get.as[AgeApp].get
```

The generated --help message does not display `@Inline` fields. Instead, the
nested fields inside the type of the `@Inline` field are shown in the --help
message.

```scala mdoc
Settings[NameApp].toCliHelp(default = NameApp())
```

## Docs

To generate documentation for you configuration, add a dependency to the
following module

```scala
libraryDependencies += "org.scalameta" %% "metaconfig-docs" % "@VERSION@"
```

First define your configuration

```scala mdoc:silent:reset
import metaconfig._
import metaconfig.annotation._
import metaconfig.generic._

case class Home(
    @Description("Address description")
    address: String = "Lakelands 2",
    @Description("Country description")
    country: String = "Iceland"
)
implicit val homeSurface: Surface[Home] = generic.deriveSurface[Home]
implicit val homeEncoder: ConfEncoder[Home] = generic.deriveEncoder[Home]

case class User(
    @Description("Name description")
    name: String = "John",
    @Description("Age description")
    age: Int = 42,
    home: Home = Home()
)
implicit val userSurface: Surface[User] = generic.deriveSurface[User]
implicit val userEncoder: ConfEncoder[User] = generic.deriveEncoder[User]
```

To generate html documentation, pass in a default value

```scala mdoc
docs.Docs.html(User())
```

The output will look like this when rendered in a markdown or html document

```scala mdoc:passthrough
println(docs.Docs.html(User()))
```

The `Docs.html` method does nothing magical, it's possible to implement custom
renderings by inspecting `Settings[T]` directly.

```scala mdoc
Settings[User].settings
val flat = Settings[User].flat(ConfEncoder[User].writeObj(User()))
flat.map { case (setting, defaultValue) =>
  s"Setting ${setting.name} of type ${setting.tpe} has default value $defaultValue"
}.mkString("\n==============\n")
```
