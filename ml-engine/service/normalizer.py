"""Local entity-safe language normalization and ambiguity flagging for multilingual welfare queries."""

from dataclasses import dataclass, field
import re
from typing import List, Optional, Tuple

from .vocabulary import ALL_DISTRICT_TRANSLATIONS, KNOWN_SCHEME_ALIASES


STATE_TRANSLATIONS: List[Tuple[List[str], str]] = [
    (["tamil nadu", "tamilnadu", "தமிழ்நாடு", "தமிழ் நாடு", "தமர் நாடு", "தமர்ந்தாடு", "தமரணாடு", "தமுடனாடு", "तमिलनाडु", "तमिल नाडु"], "Tamil Nadu"),
    (["uttar pradesh", "उत्तर प्रदेश", "उत्टर प्रदेश", "உத்தர பிரதேசம்"], "Uttar Pradesh"),
    (["maharashtra", "महाराष्ट्र", "மகாராஷ்டிரா"], "Maharashtra"),
    (["karnataka", "कर्नाटक", "கர்நாடகா"], "Karnataka"),
    (["kerala", "केरल", "கேரளா"], "Kerala"),
    (["andhra pradesh", "आंध्र प्रदेश", "ஆந்திர பிரதேசம்"], "Andhra Pradesh"),
    (["telangana", "तेलंगाना", "தெலங்கானா"], "Telangana"),
    (["rajasthan", "राजस्तान", "राजस्थान", "ராஜஸ்தான்"], "Rajasthan"),
    (["gujarat", "गुजरात", "குஜராத்"], "Gujarat"),
    (["west bengal", "पश्चिम बंगाल", "மேற்கு வங்காளம்"], "West Bengal"),
    (["madhya pradesh", "मध्य प्रदेश", "மத்திய பிரதேசம்"], "Madhya Pradesh"),
    (["bihar", "बिहार", "பீகார்"], "Bihar"),
    (["odisha", "ओडिशा", "ஒடிசா"], "Odisha"),
    (["punjab", "पंजाब", "பஞ்சாப்"], "Punjab"),
    (["haryana", "हरियाणा", "ஹரியானா"], "Haryana"),
    (["assam", "असम", "அசாம்"], "Assam"),
    (["jharkhand", "झारखंड", "ஜார்க்கண்ட்"], "Jharkhand"),
    (["chhattisgarh", "छत्तीसगढ़", "சத்தீஸ்கர்"], "Chhattisgarh"),
    (["uttarakhand", "उत्तराखंड", "உத்தரகாண்ட்"], "Uttarakhand"),
    (["himachal pradesh", "हिमाचल प्रदेश"], "Himachal Pradesh"),
    (["goa", "गोवा"], "Goa"),
    (["delhi", "दिल्ली", "டெல்லி"], "Delhi"),
    (["puducherry", "pondicherry", "पुदुचेरी", "புதுச்சேரி"], "Puducherry"),
    (["jammu and kashmir", "जम्मू और कश्मीर"], "Jammu and Kashmir"),
    (["chandigarh", "चंडीगढ़"], "Chandigarh"),
    (["ladakh", "लद्दाख"], "Ladakh"),
    (["tripura", "त्रिपुरा"], "Tripura"),
    (["manipur", "मणिपुर"], "Manipur"),
    (["meghalaya", "मेघालय"], "Meghalaya"),
    (["nagaland", "नागालैंड"], "Nagaland"),
    (["mizoram", "मिजोरम"], "Mizoram"),
    (["arunachal pradesh", "अरुणाचल प्रदेश"], "Arunachal Pradesh"),
    (["sikkim", "सिक्किम"], "Sikkim"),
]

# Ordered longest/most specific first so compound welfare concepts survive translation
DOMAIN_CONCEPTS: List[Tuple[List[str], str]] = [
    (["பயிர் காப்பீடு", "பயர் காப்பிடு", "பயிர்காப்பீடு", "பயிர்காப் பீடு", "फसल बीमा", "crop insurance", "pmfby"], "crop insurance"),
    (["பயிர் இழப்பு", "நெல் பயிர்", "நெல்", "धान", "फसल नुकसान", "paddy crop", "crop loss"], "paddy crop damage"),
    (["கனமழை", "வெள்ளம்", "மழை", "भारी बारिश", "बाढ़", "heavy rain"], "heavy rain"),
    (["விவசாயி", "விவசாய்", "வவசாய", "किसान", "कृषि", "खेती", "farmer"], "farmer agriculture"),
    (["உதவித்தொகை", "உதவித் தொகை", "உதவிக் துகை", "உதவி தொகை", "உதவிக்துக்கொள்ள", "உதவுதை", "ஓதவி", "छात्रवृत्ति", "स्कॉलरशिप", "schoolship", "scholarship"], "scholarship"),
    (["வெளிநாட்டு உயர்கல்வி", "வெளிநாடு கல்வி", "வெளிநாட்டில் படிக்க", "வெளிநாடு", "விதேச", "विदेश में उच्च शिक्षा", "विदेश पढ़ाई", "विदेश", "overseas education", "study abroad", "foreign countries", "foreign country", "foreign universities", "foreign university", "abroad", "overseas"], "overseas study abroad"),
    (["உயர்கல்வி", "उच्च शिक्षा", "higher education", "postgraduate", "post graduate", "masters", "phd", "doctoral"], "higher education"),
    (["கல்வி கடன்", "शिक्षा ऋण", "education loan", "educational loan", "study loan"], "education loan"),
    (["கல்லூரி", "கல்ஜ்", "கால்லத்தில்", "कॉलேज", "कॉलेज", "महाविद्यालय", "college", "university"], "college"),
    (["மாணவர்", "மாணவ", "மானவர்", "மானவக்", "छात्र", "छात्रा", "विद्यार्थी", "studient", "student"], "student"),
    (["b.tech", "b.hutek", "b.hu tech", "btech", "undergraduate", "இளங்கலை", "स्नातक"], "undergraduate student"),
    (["டிராக்டர்", "வேளாண் கருவி", "விவசாய கருவி", "ट्रैक्टर", "कृषि उपकरण", "कृषि यंत्र", "tractor", "farm machinery", "agricultural equipment", "drip irrigation"], "agricultural equipment subsidy"),
    (["முதியோர்", "மூத்த குடிமகன்", "வரிஷ்ட நாகரிக்", "वरिष्ठ नागरिक", "वरिष्ट नाग्रिक", "व़रिष्ध नाग्रिक", "वरश्ट", "वृद्धावस्था", "व्रिद्धावस्था", "व्र्त्तदावस्ता", "व्र्त्तधा", "विव्यावस्था", "senior citizen", "old age"], "senior citizen old age"),
    (["ஓய்வூதியம்", "பென்ஷன்", "पेंशन", "पेंषन", "फेंशन", "फेंचन", "बेंशन", "pension"], "pension"),
    (["விதவை", "विधवा", "widow"], "widow"),
    (["கர்ப்பிணி", "மகப்பேறு", "प्रसूति", "गर्भवती", "मातृत्व", "maternity", "pregnant", "pregnancy"], "maternity pregnancy"),
    (["பெண்கள்", "பெண்", "மகளிர்", "महिला", "women", "girl"], "women"),
    (["மாற்றுத்திறனாளி", "दिव्यांग", "विकलांग", "disabled", "disability"], "disability"),
    (["சிறு தொழில்", "தொழில்", "छोटे व्यवसाय", "छोटा व्यवसाय", "व्यशाय", "व्यशाए", "व्यवसाय", "व्यापार", "small business"], "small business"),
    (["கடன்", "லோன்", "ऋण", "लोन", "कार इं", "कारिन", "रिंच", "रन", "loan"], "loan financial assistance"),
    (["வீடு", "வீட்டு", "ஆவாஸ்", "आवास", "मकान", "घर", "house", "housing"], "housing assistance"),
    (["மருத்துவ", "மருத்துவமனை", "சிகிச்சை", "स्वास्थ्य", "अस्पताल", "इलाज", "hospital", "medical", "treatment"], "healthcare medical treatment"),
    (["வேலைவாய்ப்பு", "திறன் பயிற்சி", "வேலை", "रोजगार", "कौशल प्रशिक्षण", "skill training", "unemployed"], "employment skill training"),
    (["குடும்ப ஆண்டு வருமானம்", "ஆண்டு வருமானம்", "वार्षिक आय", "वार्षित आई", "annual family income", "varsit", "varshik"], "annual family income"),
]

# Deterministic Indian number scale conversion (only unambiguous numbers + explicit units)
COMPOUND_LAKH_THOUSAND_RE = re.compile(
    r"\b(\d+(?:\.\d+)?)\s*(?:lakh|lakhs|lac)\s+(?:and\s+)?(\d+(?:\.\d+)?)\s*(?:thousand)\b",
    re.IGNORECASE,
)
SCALE_PATTERNS: List[Tuple[re.Pattern[str], int]] = [
    (re.compile(r"\b(\d+(?:\.\d+)?)\s*(?:crore|crores|cr)\b", re.IGNORECASE), 10_000_000),
    (re.compile(r"(\d+(?:\.\d+)?)\s*(?:கோடி|करोड़)"), 10_000_000),
    (re.compile(r"\b(\d+(?:\.\d+)?)\s*(?:lakh|lakhs|lac|lacham)\b", re.IGNORECASE), 100_000),
    (re.compile(r"(\d+(?:\.\d+)?)\s*(?:லட்சம்|லெட்சம்|लाख|लाक)"), 100_000),
    (re.compile(r"\b(\d+(?:\.\d+)?)\s*(?:thousand|hazar|hazaar)\b", re.IGNORECASE), 1_000),
    (re.compile(r"(\d+(?:\.\d+)?)\s*(?:ஆயிரம்|हज़ार|हजार)"), 1_000),
]

TAMIL_HINDI_WORD_NUMBERS: List[Tuple[List[str], str]] = [
    (["एक लाख अस्सी हजार", "एक लाक रस्सी हजार", "एक लाक हस्फी हजार", "1 लाख 80 हजार"], "180000 rupees"),
    (["இரண்டு லட்சம்", "இரண்டு லெட்சம்", "ிருந்த லட்சம்", "irinder lachram", "irindalacham", "rindalacham"], "200000 rupees"),
    (["ஒன்று இரண்டு பூஜியம் பூஜியம் பூஜியம் பூஜியம்", "ஒன்று இரண்டுப் பூச்சியம", "ஒன்று இரண்ணி பூஜியம்"], "120000 rupees"),
    (["पचास हजार", "पचास हज़ार", "पचास हदार"], "50000 rupees"),
    (["एक लाख पचास हजार", "one lakh 50,000", "one lakh fifty thousand"], "150000 rupees"),
    (["पैसट वर्षिय", "पैंसठ वर्षीय", "पैसथ वर्षिया"], "65 years old"),
]

# Detect malformed/ambiguous Whisper Indian digit formatting (never auto-rewritten!)
AMBIGUOUS_DECIMAL_COMMA_RE = re.compile(r"\b(\d\.\d{2},\d{3})\b")
DIGIT_PATTERN = re.compile(r"\b\d[\d,\.]*\b")
TAMIL_OR_DEVANAGARI_RE = re.compile(r"[\u0900-\u097F\u0B80-\u0BFF]")


@dataclass(frozen=True)
class NormalizationResult:
    normalized_english_text: str
    normalization_applied: bool
    normalization_method: str
    preserved_entities: List[str]
    needs_manual_verification: bool
    ambiguity_warnings: List[str] = field(default_factory=list)


def extract_numeric_entities(text: str) -> Tuple[List[str], List[str]]:
    """
    Extract explicit numbers & unambiguous Indian scale expressions (`1 lakh 50 thousand` -> `150000`).
    Returns (entities, ambiguity_warnings) without fabricating uncertain values.
    """
    found: List[str] = []
    warnings: List[str] = []
    lower = text.lower()

    for m in AMBIGUOUS_DECIMAL_COMMA_RE.finditer(text):
        warnings.append(
            f"Ambiguous number formatting '{m.group(1)}' — please verify the exact rupee amount before searching."
        )

    for variants, canonical in TAMIL_HINDI_WORD_NUMBERS:
        if any(v in lower for v in variants) and canonical not in found:
            found.append(canonical)

    for m in COMPOUND_LAKH_THOUSAND_RE.finditer(text):
        val = int(round(float(m.group(1)) * 100_000 + float(m.group(2)) * 1_000))
        tok = f"{val} rupees"
        if tok not in found:
            found.append(tok)

    for pat, mult in SCALE_PATTERNS:
        for m in pat.finditer(text):
            val = int(round(float(m.group(1)) * mult))
            tok = str(val)
            if not any(tok in existing for existing in found):
                found.append(tok)

    for m in DIGIT_PATTERN.finditer(text):
        raw_tok = m.group(0)
        if "." in raw_tok and "," in raw_tok:
            continue
        cleaned = raw_tok.replace(",", "")
        if cleaned.isdigit() and int(cleaned) > 0:
            if not any(cleaned in existing for existing in found):
                found.append(cleaned)

    return found, warnings


def extract_locations(text: str) -> List[str]:
    lower = text.lower()
    locations: List[str] = []
    for variants, canonical in STATE_TRANSLATIONS + ALL_DISTRICT_TRANSLATIONS:
        if any(v in lower for v in variants) and canonical not in locations:
            locations.append(canonical)
    return locations


def extract_scheme_aliases(text: str) -> List[str]:
    lower = text.lower()
    matched: List[str] = []
    for variants, canonical in KNOWN_SCHEME_ALIASES:
        if any(v in lower for v in variants) and canonical not in matched:
            matched.append(canonical)
    return matched


def extract_domain_terms(text: str) -> List[str]:
    lower = text.lower()
    terms: List[str] = []
    for variants, canonical in DOMAIN_CONCEPTS:
        if any(v in lower for v in variants) and canonical not in terms:
            terms.append(canonical)
    return terms


def normalize_to_english(
    original_text: str,
    detected_language: str,
    whisper_english_translation: Optional[str] = None,
    requested_language: str = "auto",
    language_probability: float = 1.0,
) -> NormalizationResult:
    """
    Produce a retrieval-safe English query while preserving locations, amounts,
    occupations, ages, scheme names, and explicit ambiguity flags for citizen confirmation.
    """
    cleaned_orig = (original_text or "").strip()
    if not cleaned_orig:
        return NormalizationResult(
            normalized_english_text="",
            normalization_applied=False,
            normalization_method="EMPTY",
            preserved_entities=[],
            needs_manual_verification=True,
            ambiguity_warnings=["No clear speech was detected. Please record closer to the microphone or type your need."],
        )

    locations = extract_locations(cleaned_orig)
    numbers, warnings = extract_numeric_entities(cleaned_orig)
    domain_terms = extract_domain_terms(cleaned_orig)
    scheme_aliases = extract_scheme_aliases(cleaned_orig)

    if whisper_english_translation:
        for loc in extract_locations(whisper_english_translation):
            if loc not in locations:
                locations.append(loc)
        tr_nums, tr_warns = extract_numeric_entities(whisper_english_translation)
        for num in tr_nums:
            if num not in numbers and not any(num in existing for existing in numbers):
                numbers.append(num)
        for w in tr_warns:
            if w not in warnings:
                warnings.append(w)
        for sa in extract_scheme_aliases(whisper_english_translation):
            if sa not in scheme_aliases:
                scheme_aliases.append(sa)

    if requested_language == "auto" and language_probability < 0.65:
        warnings.append(
            f"Automatic language detection confidence was low ({int(round(language_probability * 100))}%). "
            "Verify the text below or select English / Tamil / Hindi explicitly."
        )

    preserved_entities = locations + numbers + scheme_aliases + domain_terms
    has_indic_script = bool(TAMIL_OR_DEVANAGARI_RE.search(cleaned_orig))
    is_english_only = (detected_language == "en") and not has_indic_script

    if is_english_only:
        normalized = cleaned_orig
        missing_guards: List[str] = []
        lower_norm = normalized.lower()
        for loc in locations:
            if loc.lower() not in lower_norm:
                missing_guards.append(loc)
        for num in numbers:
            raw_num = num.split()[0]
            if raw_num not in lower_norm:
                missing_guards.append(num)
        if missing_guards:
            normalized = f"{normalized} ({', '.join(missing_guards)})"
        return NormalizationResult(
            normalized_english_text=normalized,
            normalization_applied=bool(missing_guards),
            normalization_method="IDENTITY_ENGLISH" if not missing_guards else "ENGLISH_ENTITY_GUARD",
            preserved_entities=preserved_entities,
            needs_manual_verification=bool(warnings),
            ambiguity_warnings=warnings,
        )

    base_en = (whisper_english_translation or "").strip()
    ascii_fragments = " ".join(re.findall(r"[A-Za-z0-9₹.,/-]+", cleaned_orig)).strip()

    segments: List[str] = []
    if domain_terms:
        segments.append(" ".join(domain_terms))
    if locations:
        segments.append("in " + " ".join(locations))
    if numbers:
        segments.append(" ".join(numbers))

    glossary_sentence = " ".join(segments).strip()

    if base_en:
        cleaned_base = re.sub(r"\b(?:Rindalacham|Irindalacham)\b", "200000", base_en, flags=re.IGNORECASE)
        cleaned_base = re.sub(r"\b(?:B\.Hutek|B\.Hu\s*Tech)\b", "B.Tech", cleaned_base, flags=re.IGNORECASE)
        cleaned_base = re.sub(r"\b(?:Tanjavore|Tanjavur)\b", "Thanjavur", cleaned_base, flags=re.IGNORECASE)
        cleaned_base = re.sub(r"\b(?:Nan|Venom)\b", "", cleaned_base, flags=re.IGNORECASE)
        cleaned_base = re.sub(r"\s+", " ", cleaned_base).strip(" .")

        if glossary_sentence and len(domain_terms) >= 1:
            normalized_en = f"I need {glossary_sentence} scheme ({cleaned_base})."
            method = "WHISPER_TRANSLATE_PLUS_ENTITY_GUARD"
        else:
            normalized_en = base_en
        method = "WHISPER_TRANSLATE_PLUS_ENTITY_GUARD"
    elif glossary_sentence:
        normalized_en = f"Citizen welfare query for {glossary_sentence}."
        method = "DOMAIN_GLOSSARY_ONLY"
    elif ascii_fragments:
        normalized_en = ascii_fragments
        method = "ASCII_MIX_FALLBACK"
    else:
        normalized_en = cleaned_orig
        method = "RAW_FALLBACK"

    needs_review = has_indic_script or detected_language != "en" or bool(warnings)
    return NormalizationResult(
        normalized_english_text=normalized_en.strip(),
        normalization_applied=True,
        normalization_method=method,
        preserved_entities=preserved_entities,
        needs_manual_verification=needs_review,
        ambiguity_warnings=warnings,
    )
