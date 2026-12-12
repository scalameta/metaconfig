package metaconfig

import metaconfig.Conf.*

class DeriveConfDecoderExSuite extends munit.FunSuite {

  def checkError(name: String, obj: Conf, expected: String)(implicit
      loc: munit.Location,
  ): Unit = test(name) {
    ConfDecoderEx[AllTheAnnotations].read(None, obj) match {
      case Configured.NotOk(obtained) =>
        assertNoDiff(obtained.toString, expected)
      case Configured.Ok(obtained) => fail(s"Expected error, obtained=$obtained")
    }
  }

  def checkOk(name: String, obj: Conf, expected: AllTheAnnotations): Unit =
    test(name)(checkOk(obj, expected))

  def checkOk[A](cfg: Conf, out: A, in: A = null)(implicit
      loc: munit.Location,
      decoder: ConfDecoderEx[A],
  ): Unit = decoder.read(Option(in), cfg) match {
    case Configured.NotOk(err) => fail(err.toString)
    case Configured.Ok(obtained) => assertEquals[Any, Any](obtained, out)
  }

  def checkRead[A](
      cfg: Conf,
      out: Either[String, A],
      in: A,
      decoder: ConfDecoderEx[A],
  )(implicit loc: munit.Location): Unit =
    assertEquals(decoder.read(Option(in), cfg).toEither.left.map(_.msg), out)

  private def unexpected(key: String): String =
    s"found option '$key' which wasn't expected, or isn't valid in this context."

  private def mismatch(value: Conf, expected: String): String = ConfError
    .typeMismatch(expected, value).msg

  private val number = "number" -> Num(42)
  private val string = "string" -> Str("42")

  checkError(
    "typo",
    Obj(number, "sttring" -> Str("42")),
    """|found option 'sttring' which wasn't expected, or isn't valid in this context.
       |	Did you mean 'string'?
       |""".stripMargin,
  )

  checkError(
    "typo2",
    Obj(string, "nummbber" -> Str("42")),
    """|found option 'nummbber' which wasn't expected, or isn't valid in this context.
       |	Did you mean 'number'?
       |""".stripMargin,
  )

  checkOk(
    "basic",
    Obj(
      "number" -> Num(42),
      "string" -> Str("42"),
      "lst" -> Lst(Str("43") :: Nil),
    ),
    AllTheAnnotations(42, "42", List("43")),
  )

  checkOk(
    "extraName",
    Obj("extraName" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "extraName2",
    Obj("extraName2" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "deprecatedName",
    Obj("deprecatedName" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "deprecatedName2",
    Obj("deprecatedName2" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  test("iterable") {
    val obtained = IsIterable.decoderEx
      .read(None, Obj("b" -> Conf.Lst(Conf.Str("33")))).get
    assert(obtained == IsIterable(b = Iterable("33")))
  }

  test("one param") {
    val obtained = OneParam.decoderEx
      .read(Some(OneParam(42)), Obj("param" -> Num(2))).get
    val expected = OneParam(2)
    assert(obtained == expected)
  }

  test("no param") {
    val decoder = generic.deriveDecoderEx[NoParam](NoParam())
    val obtained = decoder.read(None, Obj("param" -> Num(2))).get
    val expected = NoParam()
    assert(obtained == expected)
  }

  test("either") {
    implicit val decoderOneParam: ConfDecoderEx[OneParam] = generic
      .deriveDecoderEx[OneParam](OneParam()).noTypos
    implicit val decoderHasOption: ConfDecoderEx[HasOption] = generic
      .deriveDecoderEx[HasOption](HasOption()).noTypos
    val either = implicitly[ConfDecoderEx[Either[OneParam, HasOption]]]
    assertEquals(either.read(None, Obj("param" -> Num(2))).get, Left(OneParam(2)))
    assertEquals(
      either.read(Some(Left(OneParam(1))), Obj("param" -> Num(2))).get,
      Left(OneParam(2)),
    )
    assertEquals(
      either.read(Some(Right(HasOption())), Obj("param" -> Num(2))).get,
      Left(OneParam(2)),
    )

    assertEquals(
      either.read(None, Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )
    assertEquals(
      either.read(Some(Left(OneParam(1))), Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )
    assertEquals(
      either.read(Some(Right(HasOption())), Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )

    def getMsg(c: Configured[?]) = c.getError.msg

    assertEquals(
      getMsg(either.read(None, Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
    assertEquals(
      getMsg(either.read(Some(Left(OneParam(1))), Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
    assertEquals(
      getMsg(either.read(Some(Right(HasOption())), Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
  }

  case class MissingSurface(b: Int)

  def checkOption(conf: Conf, expected: HasOption, state: HasOption = HasOption())(
      implicit decoder: ConfDecoderEx[HasOption],
  ): Unit = test("option-" + conf.toString) {
    val obtained = decoder.read(Some(state), conf).get
    assert(obtained == expected)
  }
  checkOption(Obj("b" -> Num(2)), HasOption(Some(2)))
  checkOption(Obj("a" -> Num(2)), HasOption(None))
  checkOption(Obj("b" -> Null()), HasOption(None), HasOption(Some(2)))

  test("section renames from an annotation") {
    val dec = generic.deriveDecoderEx(DeriveConfDecoderExSuite.Renamed())
      .detectSectionRenames
    checkOk(Obj("x" -> Num(2)), DeriveConfDecoderExSuite.Renamed(2))(
      implicitly,
      dec,
    )
  }

  // a decoder whose `convert` shows the state that it receives
  private def stateEcho[S, A]: ConfDecoderExT[S, A] = new ConfDecoderExT[S, A] {
    def read(state: Option[S], conf: Conf): Configured[A] = Configured
      .error("stateEcho")
    override def convert(conf: Conf): Conf = convert(None, conf)
    override def convert(state: Option[S], conf: Conf): Conf =
      Lst(conf, state.fold[Conf](Null())(x => Str(x.toString)))
  }

  def checkConvert[S](
      name: String,
      dec: ConfDecoderExT[S, ?],
      conf: Conf,
      state: S,
  )(withState: Conf, withoutState: Conf)(implicit loc: munit.Location): Unit =
    test(s"convert with state: $name") {
      assertEquals(dec.convert(Some(state), conf), withState)
      assertEquals(dec.convert(None, conf), withoutState)
      assertEquals(dec.convert(conf), withoutState)
    }

  private val c = Str("c")

  checkConvert("contramap", stateEcho[Int, Int].contramap(identity), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("map", stateEcho[Int, Int].map(identity), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("flatMap", stateEcho[Int, Int].flatMap(Configured.ok), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("except", stateEcho[Int, Int].except((_, _) => None), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("orElse", stateEcho[Int, Int].orElse(stateEcho), c, 1)(
    Lst(Lst(c, Str("1")), Str("1")),
    Lst(Lst(c, Null()), Null()),
  )

  checkConvert("noTypos", stateEcho[Int, OneParam].noTypos, c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert(
    "section renames",
    stateEcho[Int, OneParam].withSectionRenames("x" -> "y"),
    Obj("x" -> c),
    1,
  )(Lst(Obj("y" -> c), Str("1")), Lst(Obj("y" -> c), Null()))

  checkConvert(
    "canBuildOptionT",
    ConfDecoderExT.canBuildOptionT(stateEcho[Int, Int]),
    c,
    1,
  )(Lst(c, Str("1")), Lst(c, Null()))

  checkConvert(
    "canBuildOption",
    ConfDecoderExT.canBuildOption(stateEcho[Int, Int]),
    c,
    Some(1),
  )(Lst(c, Str("1")), Lst(c, Null()))

  checkConvert(
    "canBuildEither, left",
    ConfDecoderExT.canBuildEither(stateEcho[Int, Int], stateEcho[String, String]),
    c,
    Left(1),
  )(Lst(Lst(c, Str("1")), Null()), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildEither, right",
    ConfDecoderExT.canBuildEither(stateEcho[Int, Int], stateEcho[String, String]),
    c,
    Right("b"),
  )(Lst(Lst(c, Null()), Str("b")), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildEitherT",
    ConfDecoderExT.canBuildEitherT(stateEcho[Int, Int], stateEcho[Int, String]),
    c,
    1,
  )(Lst(Lst(c, Str("1")), Str("1")), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildSeqT",
    ConfDecoderExT
      .canBuildSeqT[Int, Int, List](stateEcho, implicitly, implicitly),
    Lst(c),
    1,
  )(Lst(Lst(c, Str("1"))), Lst(Lst(c, Null())))

  checkConvert(
    "canBuildSeq",
    ConfDecoderExT.canBuildSeq[Int, List](stateEcho, implicitly, implicitly),
    Lst(c),
    List(1),
  )(Lst(Lst(c, Null())), Lst(Lst(c, Null())))

  checkConvert(
    "canBuildStringMapT",
    ConfDecoderExT
      .canBuildStringMapT[Int, Int, Map](stateEcho, implicitly, implicitly),
    Obj("k" -> c),
    1,
  )(Obj("k" -> Lst(c, Str("1"))), Obj("k" -> Lst(c, Null())))

  checkConvert(
    "canBuildStringMap",
    ConfDecoderExT.canBuildStringMap[Int, Map](stateEcho, implicitly, implicitly),
    Obj("k" -> c),
    Map("k" -> 1),
  )(Obj("k" -> Lst(c, Null())), Obj("k" -> Lst(c, Null())))

  checkConvert(
    "ConfCodecExT",
    new ConfCodecExT[Int, Int](ConfEncoder.IntEncoder, stateEcho),
    c,
    1,
  )(Lst(c, Str("1")), Lst(c, Null()))

  test("convert with state: derived") {
    implicit val field: ConfDecoderEx[Int] = stateEcho
    val dec = generic.deriveDecoderEx(DeriveConfDecoderExSuite.Parent())
    val state = Some(DeriveConfDecoderExSuite.Parent(a = 5))
    val withState = Obj("a" -> Lst(c, Str("5")))
    val withoutState = Obj("a" -> Lst(c, Str("1")))
    assertEquals(dec.convert(state, Obj("a" -> c)), withState)
    assertEquals(dec.convert(None, Obj("a" -> c)), withoutState)
    assertEquals(dec.convert(state, Obj("b" -> c)), Obj("b" -> c))
  }

  private val presetState = Nested2(a = "n2", b = OneParam(80))
  private val preset = Nested2(a = "p")
  private val presets: PartialFunction[Conf, Nested2] = { case Str("p") =>
    preset
  }
  private val withPresets = Nested2.decoderEx.withPresets("preset")(presets)

  def checkPresets(conf: Conf, out: Either[String, Nested2])(implicit
      loc: munit.Location,
  ): Unit =
    test(s"presets: $conf")(checkRead(conf, out, presetState, withPresets))

  private val presetPOut = Right(preset)
  checkPresets(Obj("preset" -> Str("p")), presetPOut)

  checkPresets(
    Obj("preset" -> Str("p"), "a" -> Str("z")),
    Right(preset.copy(a = "z")),
  )

  checkPresets(
    Obj("preset" -> Str("p"), "a" -> Num(1)),
    Left(mismatch(Num(1), "String")),
  )

  checkPresets(Obj("a" -> Str("z")), Right(presetState.copy(a = "z")))

  checkPresets(
    Obj("preset" -> Str("q"), "a" -> Str("z")),
    Left("unsupported preset: preset = \"q\""),
  )

  private val plainPOut = Left("write 'preset = \"p\"' inside this section")
  checkPresets(Str("p"), plainPOut)

  private val plainQOut = Left("unsupported preset: preset = \"q\"")
  checkPresets(Str("q"), plainQOut)

  test("presets: noTypos added after withPresets") {
    val dec = generic.deriveDecoderEx(Nested2()).withPresets("preset")(presets)
      .noTypos
    checkRead(
      Obj("preset" -> Str("p"), "a" -> Str("z")),
      Right(preset.copy(a = "z")),
      presetState,
      dec,
    )
  }

  test("presets: a field") {
    implicit val nested2: ConfDecoderEx[Nested2] = withPresets
    val dec = generic.deriveDecoderEx(Nested3()).noTypos
    val state = Nested3(a = "n3", b = presetState)
    checkRead(
      Obj("b" -> Obj("preset" -> Str("p"))),
      Right(state.copy(b = preset)),
      state,
      dec,
    )
  }

  test("presets: withPresetsConverted") {
    val dec = Nested2.decoderEx
      .withPresetsConverted("preset") { case Bool(true) => Str("p") }(presets)
    val conf = Obj("preset" -> Bool(true), "a" -> Str("z"))
    val out = Right(preset.copy(a = "z"))
    checkRead(conf, out, presetState, dec)
    assertEquals(
      dec.convert(Some(presetState), conf),
      Obj("preset" -> Str("p"), "a" -> Str("z")),
    )
  }

  checkConvert(
    "presets, with the key",
    stateEcho[Nested2, Nested2].withPresets("preset")(presets),
    Obj("preset" -> Str("p")),
    presetState,
  )(Lst(Obj(), Str(preset.toString)), Lst(Obj(), Str(preset.toString)))

  checkConvert(
    "presets, without the key",
    stateEcho[Nested2, Nested2].withPresets("preset")(presets),
    Obj("a" -> Str("z")),
    presetState,
  )(
    Lst(Obj("a" -> Str("z")), Str(presetState.toString)),
    Lst(Obj("a" -> Str("z")), Null()),
  )

  private val statePresets
      : PartialFunction[(Option[Nested2], Conf), Nested2] = {
    case (state, Str("p")) => preset.copy(b = state.fold(preset.b)(_.b))
    case (Some(state), Str("r")) => state.copy(a = "r")
  }
  private val withStatePresets = Nested2.decoderEx
    .withStatePresets("preset")(statePresets)

  def checkStatePresets(
      conf: Conf,
      state: Option[Nested2],
      out: Either[String, Nested2],
  )(implicit loc: munit.Location): Unit = test(
    s"state presets: $conf over $state",
  )(checkRead(conf, out, state.orNull, withStatePresets))

  checkStatePresets(
    Obj("preset" -> Str("p")),
    Some(presetState),
    Right(preset.copy(b = presetState.b)),
  )

  private val presetPOverNoneOut = Right(preset)
  checkStatePresets(Obj("preset" -> Str("p")), None, presetPOverNoneOut)

  checkStatePresets(
    Obj("preset" -> Str("p"), "a" -> Str("z")),
    Some(presetState),
    Right(preset.copy(a = "z", b = presetState.b)),
  )

  checkStatePresets(
    Obj("preset" -> Str("q")),
    Some(presetState),
    Left("unsupported preset: preset = \"q\""),
  )

  checkStatePresets(
    Str("p"),
    Some(presetState),
    Left("write 'preset = \"p\"' inside this section"),
  )

  checkStatePresets(
    Str("q"),
    Some(presetState),
    Left("unsupported preset: preset = \"q\""),
  )

  checkStatePresets(
    Str("r"),
    Some(presetState),
    Left("write 'preset = \"r\"' inside this section"),
  )

  private val plainROverNoneOut = Left("unsupported preset: preset = \"r\"")
  checkStatePresets(Str("r"), None, plainROverNoneOut)

  checkConvert(
    "state presets",
    stateEcho[Nested2, Nested2].withStatePresets("preset")(statePresets),
    Obj("preset" -> Str("p")),
    presetState,
  )(
    Lst(Obj(), Str(preset.copy(b = presetState.b).toString)),
    Lst(Obj(), Str(preset.toString)),
  )

  private val renameState = Nested2(a = "n2")

  // the section's or the state's `a`, followed by the numbers in `x` and `y`
  private val concat: (Option[Nested2], Obj) => Conf = (state, section) => {
    val values = List("x", "y").flatMap(section.field)
    if (values.exists(!_.isInstanceOf[Num])) null
    else if (section.field("x").contains(Num(0))) Obj.empty
    else {
      val a = section.field("a") match {
        case Some(Str(a)) => a
        case _ => state.fold("")(_.a)
      }
      Str(values.collect { case Num(v) => v.toString }.mkString(a, "", ""))
    }
  }

  private val withRename = Nested2.decoderEx
    .withSectionRename("x", "y")("a")(concat)

  def checkRename(conf: Conf, out: Either[String, Nested2])(implicit
      loc: munit.Location,
  ): Unit = test(s"rename with state: $conf")(
    checkRead(conf, out, renameState, withRename),
  )

  private val renameXOut = Right(renameState.copy(a = "n21"))
  checkRename(Obj("x" -> Num(1)), renameXOut)

  private val renameYOut = Right(renameState.copy(a = "n22"))
  checkRename(Obj("y" -> Num(2)), renameYOut)

  checkRename(
    Obj("x" -> Num(12), "y" -> Num(34)),
    Right(renameState.copy(a = "n21234")),
  )

  checkRename(
    Obj("x" -> Num(1), "a" -> Str("z")),
    Right(renameState.copy(a = "z1")),
  )

  checkRename(
    Obj("x" -> Num(0), "a" -> Str("z")),
    Right(renameState.copy(a = "z")),
  )

  test("rename with state: neither old name") {
    val dec = Nested2.decoderEx
      .withSectionRename("x", "y")("a")((_, _) => fail("conv called"))
    checkOk(
      Obj("b" -> Obj("param" -> Num(3))),
      renameState.copy(b = OneParam(3)),
      renameState,
    )(implicitly, dec)
  }

  test("rename with state: conv returns null") {
    val conf = Obj("x" -> Str("q"))
    val out = Left(unexpected("x"))
    val withState = conf
    checkRead(conf, out, renameState, withRename)
    assertEquals(withRename.convert(Some(renameState), conf), withState)
  }

  test("rename with state: a later rename of the same key") {
    val dec = withRename.withSectionRename("y")("b.param")((_, section) =>
      section.field("y").orNull,
    )
    checkRead(
      Obj("x" -> Num(1), "y" -> Num(2)),
      Right(renameState.copy(a = "n212", b = OneParam(2))),
      renameState,
      dec,
    )
    checkRead(
      Obj("x" -> Num(1)),
      Right(renameState.copy(a = "n21")),
      renameState,
      dec,
    )
    checkRead(
      Obj("y" -> Num(2)),
      Right(renameState.copy(a = "n22", b = OneParam(2))),
      renameState,
      dec,
    )
  }

  test("rename with state: not shared, then a plain rename of the same key") {
    val dec = Nested2.decoderEx
      .withSectionRename("x")("a", shared = false)((_, section) =>
        section.field("x") match {
          case Some(Str(v)) => Str(v + "!")
          case _ => null
        },
      ).withSectionRenames("x" -> "b.param")
    checkRead(
      Obj("x" -> Str("q")),
      Right(renameState.copy(a = "q!")),
      renameState,
      dec,
    )
    checkRead(
      Obj("x" -> Num(3)),
      Right(renameState.copy(b = OneParam(3))),
      renameState,
      dec,
    )
  }

  test("rename with state: convert") {
    val conf = Obj("x" -> Num(1))
    val converted = withRename.convert(Some(renameState), conf)
    assertEquals(converted, Obj("a" -> Str("n21")))
    assertEquals(
      withRename.read(Some(renameState), converted),
      withRename.read(Some(renameState), conf),
    )
  }

  test("rename with state: noTypos added after the rename") {
    val dec = generic.deriveDecoderEx(Nested2())
      .withSectionRename("x", "y")("a")(concat).noTypos
    checkRead(
      Obj("x" -> Num(1)),
      Right(renameState.copy(a = "n21")),
      renameState,
      dec,
    )
  }

  test("rename with state: added before withPresets") {
    val dec = withRename.withPresets("preset")(presets)
    checkRead(
      Obj("preset" -> Str("p"), "x" -> Num(1)),
      Right(preset.copy(a = "p1")),
      renameState,
      dec,
    )
  }

  test("rename with state: added after withPresets") {
    val dec = withPresets.withSectionRename("x", "y")("a")(concat)
    checkRead(
      Obj("preset" -> Str("p"), "x" -> Num(1)),
      Right(preset.copy(a = "n21")),
      renameState,
      dec,
    )
  }

  test("rename with state: an object merges into the section") {
    val dec = Nested3.decoderEx
      .withSectionRename("x")("b")((_, _) => Obj("a" -> Str("w")))
    checkOk(
      Obj("x" -> Num(1), "b" -> Obj("b" -> Obj("param" -> Num(3)))),
      Nested3(b = Nested2(a = "w", b = OneParam(3))),
    )(implicitly, dec)
  }

  test("rename with state: an old name that is a path") {
    val conf = Obj("b" -> Obj("a" -> Str("q"), "b" -> Obj("param" -> Num(3))))
    val dec = Nested3.decoderEx.withSectionRename("b.a")("a") { (_, section) =>
      assertEquals[Conf, Conf](section, conf)
      Str("w")
    }
    val out = Nested3(a = "w", b = Nested2(b = OneParam(3)))
    checkOk(conf, out)(implicitly, dec)
  }

  test("rename with state: an absent old name that is a path") {
    val conf = Obj("x" -> Num(1))
    val dec = Nested2.decoderEx
      .withSectionRename("x", "old.a")("a")((_, _) => Str("q"))
    val out = Right(renameState.copy(a = "q"))
    checkRead(conf, out, renameState, dec)
    assertEquals[Conf, Conf](
      dec.convert(Some(renameState), conf),
      Obj("a" -> Str("q")),
    )
  }

  test("rename with state: an absent old path under a plain value") {
    val conf = Obj("x" -> Num(1), "a" -> Str("s"))
    val dec = Nested2.decoderEx
      .withSectionRename("x", "a.z")("b.param")((_, _) => Num(3))
    checkRead(
      conf,
      Right(renameState.copy(a = "s", b = OneParam(3))),
      renameState,
      dec,
    )
    assertEquals[Conf, Conf](
      dec.convert(Some(renameState), conf),
      Obj("a" -> Str("s"), "b" -> Obj("param" -> Num(3))),
    )
  }

  private val withAdd = IsIterable.decoderEx
    .withSectionRename("add")("b") { (state, section) =>
      val add = section.field("add") match {
        case Some(Lst(values)) => values
        case _ => Nil
      }
      val b = section.field("b") match {
        case Some(Lst(values)) => values
        case _ => state.fold(List.empty[Conf])(_.b.map(Str(_)).toList)
      }
      Lst(b ++ add)
    }

  test("rename with state: append to the section's list") {
    checkOk(
      Obj("add" -> Lst(Str("q")), "b" -> Lst(Str("p"))),
      IsIterable(b = List("p", "q")),
    )(implicitly, withAdd)
  }

  test("rename with state: append to the state's list") {
    checkOk(
      Obj("add" -> Lst(Str("q"))),
      IsIterable(b = List("s", "q")),
      IsIterable(b = List("s")),
    )(implicitly, withAdd)
  }

  test("rename: a partial rename to its own name") {
    val dec = IsIterable.decoderEx.withSectionRenames(
      annotation.SectionRename.partial { case Str("all") => Lst(Nil) }("b", "b"),
    )
    val conf = Obj("b" -> Str("all"))
    checkOk(conf, IsIterable(b = Nil), IsIterable(b = List("s")))(
      implicitly,
      dec,
    )
    assertEquals(dec.convert(conf), Obj("b" -> Lst(Nil)))
  }

  test("shared rename: one old key, two new names") {
    val dec = Nested2.decoderEx.withSectionRenames(
      annotation.SectionRename
        .shared { case Num(v) => Str(v.toString) }("x", "a"),
      "x" -> "b.param",
    )
    checkRead(
      Obj("x" -> Num(3)),
      Right(renameState.copy(a = "3", b = OneParam(3))),
      renameState,
      dec,
    )
  }

  test("shared rename: after a partial rename of the same key") {
    val dec = Nested2.decoderEx.withSectionRenames(
      annotation.SectionRename.partial { case Str(v) => Str(v + "!") }("x", "a"),
      annotation.SectionRename.shared("x", "b.param"),
    )
    checkOk(Obj("x" -> Str("q")), renameState.copy(a = "q!"), renameState)(
      implicitly,
      dec,
    )
    checkOk(Obj("x" -> Num(3)), renameState.copy(b = OneParam(3)), renameState)(
      implicitly,
      dec,
    )
  }

  import DeriveConfDecoderExSuite.Page

  private val withGrow = generic.deriveDecoderEx(Page())
    .withSectionRename("grow")("width") { (state, section) =>
      section.field("grow") match {
        case Some(Num(grow)) => Num(grow + state.getOrElse(Page()).width)
        case _ => null
      }
    }
  private val withOverrides = withGrow.withOverridesConverted("overrides")

  private def overridesK(section: Conf): (String, Conf) = "overrides" ->
    Obj("k" -> section)

  private val grow5 = Obj("width" -> Num(100), overridesK(Obj("grow" -> Num(5))))

  def checkOverrides(
      name: String,
      dec: ConfDecoderEx[Page],
      conf: Conf,
      state: Option[Page] = None,
  )(out: Conf)(implicit loc: munit.Location): Unit =
    test(s"overrides: $name")(assertEquals(dec.convert(state, conf), out))

  checkOverrides("a section", withOverrides, grow5)(
    Obj("width" -> Num(100), overridesK(Obj("width" -> Num(105)))),
  )

  checkOverrides(
    "a parent that does not read",
    withOverrides,
    Obj("width" -> Str("x"), overridesK(Obj("grow" -> Num(5)))),
    Some(Page(90)),
  )(Obj("width" -> Str("x"), overridesK(Obj("width" -> Num(95)))))

  private val nested = Obj(
    "width" -> Num(100),
    overridesK(Obj("grow" -> Num(5), overridesK(Obj("grow" -> Num(1))))),
  )

  checkOverrides("a nested section", withOverrides, nested)(Obj(
    "width" -> Num(100),
    overridesK(Obj("width" -> Num(105), overridesK(Obj("width" -> Num(106))))),
  ))

  private val plain = Obj(overridesK(Str("x")))

  checkOverrides("a plain value", withOverrides, plain)(plain)

  test("overrides: a converted section reads as the original") {
    def width(conf: Conf): Int = {
      val page = withOverrides.read(None, conf).get
      withOverrides.read(Some(page), page.overrides.field("k").get).get.width
    }
    assertEquals(width(withOverrides.convert(None, grow5)), width(grow5))
  }

  test("overrides: read keeps the sections as written") {
    checkOk(grow5, Page(100, Obj("k" -> Obj("grow" -> Num(5)))))(
      implicitly,
      withOverrides,
    )
  }

  checkConvert(
    "overrides",
    stateEcho[Page, Page].withOverridesConverted("overrides"),
    Obj(overridesK(c)),
    Page(90),
  )(
    Lst(Obj(overridesK(c)), Str(Page(90).toString)),
    Lst(Obj(overridesK(c)), Null()),
  )

  private val noTyposLast = withGrow.withOverridesConverted("overrides").noTypos

  test("overrides: noTypos added last, read") {
    checkOk(Obj("grow" -> Num(5)), Page(95), Page(90))(implicitly, noTyposLast)
  }

  checkOverrides("noTypos added last", noTyposLast, grow5)(
    Obj("width" -> Num(100), overridesK(Obj("width" -> Num(105)))),
  )

  private val presetsInside = withGrow
    .withPresets("preset") { case Str("wide") => Page(120) }
    .withOverridesConverted("overrides").noTypos

  test("overrides: noTypos added last, presets inside, read") {
    checkOk(Obj("preset" -> Str("wide"), "grow" -> Num(5)), Page(125))(
      implicitly,
      presetsInside,
    )
  }

  checkOverrides(
    "noTypos added last, presets inside",
    presetsInside,
    Obj("preset" -> Str("wide"), overridesK(Obj("grow" -> Num(5)))),
  )(Obj("preset" -> Str("wide"), overridesK(Obj("width" -> Num(125)))))

}

object DeriveConfDecoderExSuite {
  @annotation.SectionRename("x", "a")
  case class Renamed(a: Int = 1)
  object Renamed {
    implicit val surface: generic.Surface[Renamed] = generic.deriveSurface
  }

  case class Parent(a: Int = 1, b: String = "b")
  object Parent {
    implicit val surface: generic.Surface[Parent] = generic.deriveSurface
  }

  case class Page(width: Int = 80, overrides: Conf.Obj = Conf.Obj.empty)
  object Page {
    implicit val surface: generic.Surface[Page] = generic.deriveSurface
  }
}
