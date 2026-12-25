package core.exception

@OptIn(ExperimentalJsExport::class)
@JsExport
sealed class IllegalFileException(
    message: String,
) : Throwable(message) {
    class UnknownVsqVersion : IllegalFileException("Cannot identify the version of the loaded vsqx file.")

    class XmlRootNotFound : IllegalFileException("The root element is not found in the xml file.")

    class XmlElementNotFound(
        name: String,
    ) : IllegalFileException("The required element <$name> is not found in the xml file.")

    class XmlElementValueIllegal(
        name: String,
    ) : IllegalFileException("The required element <$name> has an illegal value.")

    class XmlElementAttributeValueIllegal(
        attribute: String,
        elementName: String,
    ) : IllegalFileException(
            "The required attribute \"$attribute\" in element <$elementName> is missing or has in illegal value.",
        )

    class IllegalMidiFile : IllegalFileException("Cannot parse this file as a MIDI file.")

    class IllegalTsslnFile : IllegalFileException("Cannot parse this file as a tssln file.")

    class IllegalVprxFile : IllegalFileException("Cannot parse this file as a vprx file.")

    class IllegalVogFile : IllegalFileException("Cannot parse this file as a vog file.")

    class IllegalY77File : IllegalFileException("Cannot parse this file as a y77 file.")

    class IllegalVvprojFile : IllegalFileException("Cannot parse this file as a vvproj file.")

    class IllegalNnFile : IllegalFileException("Cannot parse this file as an nn file.")

    class IllegalAispFile : IllegalFileException("Cannot parse this file as an aisp file.")

    class IllegalMtpFile : IllegalFileException("Cannot parse this file as an mtp file.")

    class IllegalAceFile : IllegalFileException("Cannot parse this file as an ace file.")

    class IllegalTssprjFile : IllegalFileException("Cannot parse this file as a tssprj file.")

    class IllegalTsmslnFile : IllegalFileException("Cannot parse this file as a tsmsln file.")

    class IllegalVshpFile : IllegalFileException("Cannot parse this file as a vshp file.")

    class IllegalCcstFile : IllegalFileException("Cannot parse this file as a ccst file.")

    class IllegalVxfFile : IllegalFileException("Cannot parse this file as a vxf file.")

    class IllegalVfpFile : IllegalFileException("Cannot parse this file as a vfp file.")

    class IllegalDsFile : IllegalFileException("Cannot parse this file as a ds file.")

    class IllegalVspxFile : IllegalFileException("Cannot parse this file as a vspx file.")

    class IllegalDspxFile : IllegalFileException("Cannot parse this file as a dspx file.")

    class IllegalXvsqFile : IllegalFileException("Cannot parse this file as an xvsq file.")

    class IllegalJsonFile : IllegalFileException("Cannot parse this file as a json file.")

    class IllegalTlpxFile : IllegalFileException("Cannot parse this file as a tlpx file.")

    class IllegalSvip3File : IllegalFileException("Cannot parse this file as an svip3 file.")

    class IllegalPsProjectFile : IllegalFileException("Cannot parse this file as a ps_project file.")

    class IllegalAcepFile : IllegalFileException("Cannot parse this file as an acep file.")

    class IllegalSvipFile : IllegalFileException("Cannot parse this file as an svip file.")
}
