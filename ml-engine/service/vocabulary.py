"""Multilingual welfare domain vocabulary builder derived from the 4,703-scheme catalog."""

import csv
import logging
from pathlib import Path
import re
from typing import Dict, List, Set, Tuple

from .config import SCHEMES_CACHE_PATH

logger = logging.getLogger(__name__)

# All 38 Districts of Tamil Nadu (canonical spellings + common ASR phonetic/native variants)
TAMIL_NADU_DISTRICTS: List[Tuple[List[str], str]] = [
    (["ariyalur", "அரியலூர்"], "Ariyalur"),
    (["chengalpattu", "செங்கல்பட்டு"], "Chengalpattu"),
    (["chennai", "சென்னை", "சின்னை", "चेन्नई"], "Chennai"),
    (["coimbatore", "கோயம்புத்தூர்", "கோவை", "कोयंबटूर"], "Coimbatore"),
    (["cuddalore", "கடலூர்"], "Cuddalore"),
    (["dharmapuri", "தர்மபுரி"], "Dharmapuri"),
    (["dindigul", "திண்டுக்கல்"], "Dindigul"),
    (["erode", "ஈரோடு"], "Erode"),
    (["kallakurichi", "கள்ளக்குறிச்சி"], "Kallakurichi"),
    (["kancheepuram", "kanchipuram", "காஞ்சிபுரம்"], "Kancheepuram"),
    (["kanniyakumari", "kanyakumari", "கன்னியாகுமரி"], "Kanyakumari"),
    (["karur", "கரூர்"], "Karur"),
    (["krishnagiri", "கிருஷ்ணகிரி"], "Krishnagiri"),
    (["madurai", "மதுரை", "मदुरै"], "Madurai"),
    (["mayiladuthurai", "மயிலாடுதுறை"], "Mayiladuthurai"),
    (["nagapattinam", "நாகப்பட்டினம்"], "Nagapattinam"),
    (["namakkal", "நாமக்கல்"], "Namakkal"),
    (["nilgiris", "ooty", "நீலகிரி", "உதகமண்டலம்"], "Nilgiris"),
    (["perambalur", "பெரம்பலூர்"], "Perambalur"),
    (["pudukkottai", "புதுக்கோட்டை"], "Pudukkottai"),
    (["ramanathapuram", "ராமநாதபுரம்"], "Ramanathapuram"),
    (["ranipet", "ராணிப்பேட்டை"], "Ranipet"),
    (["salem", "சேலம்", "सेलम"], "Salem"),
    (["sivaganga", "sivagangai", "சிவகங்கை"], "Sivaganga"),
    (["tenkasi", "தென்காசி"], "Tenkasi"),
    (["thanjavur", "tanjavur", "tanjavore", "தஞ்சாவூர்", "தன்சாவோர்", "தஞ்சாவோர்", "तंजावुर"], "Thanjavur"),
    (["theni", "தேனி"], "Theni"),
    (["thoothukudi", "tuticorin", "தூத்துக்குடி"], "Thoothukudi"),
    (["tiruchirappalli", "trichy", "திருச்சிராப்பள்ளி", "திருச்சி"], "Tiruchirappalli"),
    (["tirunelveli", "திருநெல்வேலி", "நெல்லை"], "Tirunelveli"),
    (["tirupathur", "tirupattur", "திருப்பத்தூர்"], "Tirupathur"),
    (["tiruppur", "திருப்பூர்"], "Tiruppur"),
    (["tiruvallur", "thiruvallur", "திருவள்ளூர்"], "Tiruvallur"),
    (["tiruvannamalai", "thiruvannamalai", "திருவண்ணாமலை"], "Tiruvannamalai"),
    (["tiruvarur", "thiruvarur", "திருவாரூர்"], "Tiruvarur"),
    (["vellore", "வேலூர்"], "Vellore"),
    (["viluppuram", "villupuram", "விழுப்புரம்"], "Viluppuram"),
    (["virudhunagar", "விருதுநகர்"], "Virudhunagar"),
]

MAJOR_INDIAN_DISTRICTS: List[Tuple[List[str], str]] = [
    (["pune", "पुणे"], "Pune"),
    (["nagpur", "नागपुर"], "Nagpur"),
    (["mumbai", "मुंबई"], "Mumbai"),
    (["nashik", "नासिक"], "Nashik"),
    (["jaipur", "जयपुर"], "Jaipur"),
    (["jodhpur", "जोधपुर"], "Jodhpur"),
    (["udaipur", "उदयपुर"], "Udaipur"),
    (["lucknow", "लखनऊ"], "Lucknow"),
    (["varanasi", "वाराणसी"], "Varanasi"),
    (["kanpur", "कानपुर"], "Kanpur"),
    (["prayagraj", "allahabad", "प्रयागराज"], "Prayagraj"),
    (["bengaluru", "bangalore", "बेंगलुरु", "பெங்களூரு"], "Bengaluru"),
    (["mysuru", "mysore", "मैसूर"], "Mysuru"),
    (["hyderabad", "हैदराबाद", "ஹைதராபாத்"], "Hyderabad"),
    (["vijayawada", "विजयवाड़ा"], "Vijayawada"),
    (["patna", "पटना"], "Patna"),
    (["bhopal", "भोपाल"], "Bhopal"),
    (["indore", "इंदौर"], "Indore"),
    (["ahmedabad", "अहमदाबाद"], "Ahmedabad"),
    (["surat", "सूरत"], "Surat"),
    (["kolkata", "कोलकाता"], "Kolkata"),
    (["kochi", "कोच्चि", "கொச்சி"], "Kochi"),
    (["thiruvananthapuram", "trivandrum", "तिरुवनंतपुरम"], "Thiruvananthapuram"),
    (["bhubaneswar", "भुवनेश्वर"], "Bhubaneswar"),
]

ALL_DISTRICT_TRANSLATIONS: List[Tuple[List[str], str]] = TAMIL_NADU_DISTRICTS + MAJOR_INDIAN_DISTRICTS

# Curated scheme acronyms and popular canonical titles across the 4,703-scheme catalog
KNOWN_SCHEME_ALIASES: List[Tuple[List[str], str]] = [
    (["pm-usp", "pm usp", "central sector scheme of scholarship"], "PM-USP Central Sector Scholarship"),
    (["pmfby", "fasal bima", "crop insurance", "பயிர் காப்பீடு", "फसल बीमा"], "Crop Insurance Scheme (PMFBY)"),
    (["pmay", "awas yojana", "pradhan mantri awas"], "Pradhan Mantri Awas Yojana (PMAY)"),
    (["nsap", "old age pension", "indira gandhi national old age pension", "वृद्धावस्था पेंशन", "முதியோர் ஓய்வூதியம்"], "NSAP Old Age Pension"),
    (["mudra", "pmmy", "micro units development"], "Pradhan Mantri Mudra Yojana (PMMY)"),
    (["ayushman bharat", "pmjay", "pm-jay"], "Ayushman Bharat PM-JAY"),
    (["uzhavar pathukappu", "உழவர் பாதுகாப்பு"], "Chief Minister Uzhavar Pathukappu Thittam"),
    (["post matric scholarship", "post-matric scholarship"], "Post Matric Scholarship"),
    (["pudhumai penn", "புதுமைப் பெண்"], "Moovalur Ramamirtham Pudhumai Penn Scheme"),
    (["magalir urimai", "மகளிர் உரிமை"], "Kalaignar Magalir Urimai Thogai"),
    (["widow pension", "விதவை ஓய்வூதியம்", "विधवा पेंशन"], "Widow Pension Scheme"),
    (["disability pension", "udid", "மாற்றுத்திறனாளி ஓய்வூதியம்", "दिव्यांग पेंशन"], "Disability Pension Scheme"),
]


class CatalogDomainVocabulary:
    """In-memory domain vocabulary extracted deterministically from schemes_cache.csv."""

    def __init__(self, cache_path: Path = SCHEMES_CACHE_PATH) -> None:
        self.cache_path = Path(cache_path)
        self.scheme_count: int = 0
        self.states: List[str] = []
        self.categories: List[str] = []
        self.top_keywords: List[str] = []
        self.scheme_acronyms: List[str] = []
        self.hotwords_string: str = ""
        self._load_catalog_vocab()

    def _load_catalog_vocab(self) -> None:
        states_set: Set[str] = set()
        cat_counts: Dict[str, int] = {}
        kw_counts: Dict[str, int] = {}
        acronyms: Set[str] = {"PM-USP", "PMFBY", "PMAY", "NSAP", "PMMY", "PM-JAY", "MUDRA"}

        if self.cache_path.exists():
            with open(self.cache_path, encoding="utf-8") as fh:
                reader = csv.DictReader(fh)
                for row in reader:
                    self.scheme_count += 1
                    st = (row.get("scheme_state") or "").strip()
                    if st and st.lower() not in ("all india", "unspecified", "unknown"):
                        states_set.add(st)
                    for c in (row.get("scheme_category") or "").split(","):
                        c_clean = c.strip()
                        if c_clean:
                            cat_counts[c_clean] = cat_counts.get(c_clean, 0) + 1
                    for kw in re.split(r"[;,|]", row.get("keywords") or ""):
                        kw_clean = kw.strip()
                        if 3 <= len(kw_clean) <= 32:
                            kw_counts[kw_clean] = kw_counts.get(kw_clean, 0) + 1
                    name = row.get("scheme_name") or ""
                    for acr in re.findall(r"\b[A-Z]{2,}(?:-[A-Z]{2,})?\b", name):
                        if 3 <= len(acr) <= 10 and acr not in ("THE", "AND", "FOR", "ALL", "GOVT"):
                            acronyms.add(acr)

        self.states = sorted(states_set)
        self.categories = [k for k, _ in sorted(cat_counts.items(), key=lambda kv: -kv[1])[:12]]
        self.top_keywords = [k for k, _ in sorted(kw_counts.items(), key=lambda kv: -kv[1])[:35]]
        self.scheme_acronyms = sorted(acronyms)[:20]

        hotword_items = [
            "Tamil Nadu", "Maharashtra", "Uttar Pradesh", "Rajasthan", "Karnataka",
            "Thanjavur", "Chennai", "Coimbatore", "Madurai", "Tiruchirappalli",
            "scholarship", "crop insurance", "pension", "senior citizen", "farmer",
            "widow", "disability", "business loan", "housing", "healthcare",
            "lakh", "crore", "rupees", "annual family income",
            "PMFBY", "PM-USP", "PMAY", "NSAP", "MUDRA",
        ]
        # Append top catalog keywords not already covered
        seen = {h.lower() for h in hotword_items}
        for kw in self.top_keywords:
            if kw.lower() not in seen and len(hotword_items) < 42:
                hotword_items.append(kw)
                seen.add(kw.lower())
        self.hotwords_string = ", ".join(hotword_items)

    def build_initial_prompt(self, language: str) -> str:
        """
        Build a concise language-specific domain anchor prompt (under 224 tokens).
        Uses abstract welfare phrasing without enumerating city or number lists so
        Whisper never parrots prompt cities/units over genuine user speech.
        """
        lang = (language or "auto").strip().lower()
        if lang == "ta":
            return (
                "தமிழ்நாடு அரசு நலத்திட்டம்: மாணவர் கல்வி உதவித்தொகை, விவசாயி பயிர் காப்பீடு, "
                "முதியோர் விதவை மாற்றுத்திறனாளி ஓய்வூதியம், மருத்துவ உதவி, சிறு தொழில் கடன், வீடு."
            )
        if lang == "hi":
            return (
                "भारत सरकार एवं राज्य जनकल्याण योजना: छात्रवृत्ति शिक्षा, किसान फसल बीमा, "
                "वरिष्ठ नागरिक वृद्धावस्था विधवा दिव्यांग पेंशन, स्वास्थ्य अस्पताल सहायता, छोटे व्यवसाय ऋण, आवास।"
            )
        if lang == "ta-en":
            return (
                "Citizen government welfare query in Tamil and English: "
                "student scholarship, farmer crop insurance, pension, healthcare, housing, business loan."
            )
        if lang == "en":
            return (
                "Indian government welfare scheme inquiry regarding college student scholarship, "
                "farmer crop insurance, senior citizen pension, healthcare surgery, housing, or business loan."
            )
        return (
            "Indian government scheme inquiry in English, Tamil, or Hindi regarding scholarship, "
            "farmer crop insurance, pension, healthcare, housing, or loan. உதவித்தொகை விவசாயி. छात्रवृत्ति किसान पेंशन।"
        )

    def build_hotwords(self, language: str) -> str:
        """Conservative scheme acronym hotwords only when explicitly enabled."""
        return "PMFBY, PM-USP, PMAY, NSAP, MUDRA"


_VOCAB_SINGLETON: CatalogDomainVocabulary | None = None


def get_domain_vocabulary() -> CatalogDomainVocabulary:
    global _VOCAB_SINGLETON
    if _VOCAB_SINGLETON is None:
        _VOCAB_SINGLETON = CatalogDomainVocabulary()
        logger.info(
            "Loaded CatalogDomainVocabulary: schemes=%d states=%d categories=%d districts=%d",
            _VOCAB_SINGLETON.scheme_count,
            len(_VOCAB_SINGLETON.states),
            len(_VOCAB_SINGLETON.categories),
            len(ALL_DISTRICT_TRANSLATIONS),
        )
    return _VOCAB_SINGLETON
