"""Bilingual Hindi+English TF-IDF + LogisticRegression classifier with deterministic fallback."""

from dataclasses import dataclass

import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import FeatureUnion

CATEGORY_DEPARTMENT_MAP: dict[str, str] = {
    "water": "Drinking Water & Sanitation",
    "sanitation": "Drinking Water & Sanitation",
    "roads": "Public Works & Drainage",
    "electricity": "Public Works & Drainage",
    "health": "Panchayat Secretariat",
    "general": "Panchayat Secretariat",
    "other": "Panchayat Secretariat",
}

_TRAINING_DATA: list[tuple[str, str]] = [
    ("Handpump broken and not pumping drinking water", "water"),
    ("Tap water pipeline leak near primary school", "water"),
    ("Dirty contaminated water supply in ward tank", "water"),
    ("Borewell motor burned out no water supply", "water"),
    ("Need chlorination for village overhead water tank", "water"),
    ("हैंडपंप तीन दिन से खराब है पीने का पानी नहीं आ रहा", "water"),
    ("नल से गंदा पानी आ रहा है और पेयजल पाइपलाइन टूटी है", "water"),
    ("गांव की पानी टंकी में लीकेज है जल संकट है", "water"),
    ("बोरवेल मोटर जल गई है पानी की सप्लाई बंद है", "water"),
    ("Open drain clogged and overflowing with dirty sewage", "sanitation"),
    ("Garbage heap not collected near market square", "sanitation"),
    ("Community toilet damaged sewer smell in lane", "sanitation"),
    ("Drain cleaning and village sweeping not done for days", "sanitation"),
    ("नाली जाम है और गंदा पानी सड़क पर बह रहा है", "sanitation"),
    ("मोहल्ले में कचरा और कूड़ा नहीं उठ रहा बदबू फैल रही है", "sanitation"),
    ("शौचालय की सफाई नहीं हुई गंदगी बहुत है", "sanitation"),
    ("सीवर लाइन बंद होने से गंदगी जमा है", "sanitation"),
    ("Large potholes on main approach road causing accidents", "roads"),
    ("Culvert collapsed after heavy rain street muddy", "roads"),
    ("Damaged kharanja road repair needed near temple", "roads"),
    ("Waterlogging on main village lane due to broken road", "roads"),
    ("मुख्य सड़क पर बड़े गड्ढे हो गए हैं पुलिया टूट गई है", "roads"),
    ("खड़ंजा रास्ता टूट गया है बारिश से जलभराव है", "roads"),
    ("पक्की सड़क में गड्ढे से आवागमन बाधित है", "roads"),
    ("Village transformer sparked and burned last night", "electricity"),
    ("Three streetlights not working near bus stand", "electricity"),
    ("Hanging live electric wire on broken pole", "electricity"),
    ("Low voltage and frequent power cut in ward", "electricity"),
    ("बिजली का ट्रांसफार्मर जल गया है अंधेरा छाया है", "electricity"),
    ("गली की स्ट्रीट लाइट बंद है बिजली का तार टूट गया है", "electricity"),
    ("खंभे से बिजली का तार लटक रहा है वोल्टेज कम है", "electricity"),
    ("Primary health clinic dispensary out of fever medicine", "health"),
    ("Need mosquito fogging near pond dengue cases rising", "health"),
    ("Anganwadi centre child vaccination session delayed", "health"),
    ("Doctor absent at village sub health centre", "health"),
    ("अस्पताल में बुखार की दवाई नहीं मिल रही स्वास्थ्य केंद्र बंद है", "health"),
    ("आंगनवाड़ी में टीकाकरण नहीं हुआ मच्छर बहुत बढ़ गए हैं", "health"),
    ("प्राथमिक स्वास्थ्य केंद्र में डॉक्टर उपलब्ध नहीं हैं", "health"),
    ("Ration card new member addition pending for months", "general"),
    ("Old age widow pension installment not credited", "general"),
    ("MGNREGA job card wage payment delayed", "general"),
    ("Birth and death certificate verification pending", "general"),
    ("राशन कार्ड में नाम जोड़ने का काम अटका है", "general"),
    ("वृद्धावस्था पेंशन और मनरेगा मजदूरी नहीं मिली", "general"),
    ("आवास योजना की किस्त और प्रमाणपत्र लंबित है", "general"),
]

_RULE_FALLBACK_KEYWORDS: tuple[tuple[str, tuple[str, ...]], ...] = (
    ("water", ("handpump", "water", "borewell", "tap", "हैंडपंप", "पानी", "नल", "पेयजल", "टंकी")),
    (
        "sanitation",
        ("drain", "garbage", "toilet", "sewer", "नाली", "कचरा", "कूड़ा", "शौचालय", "सफाई"),
    ),
    (
        "roads",
        ("road", "pothole", "culvert", "kharanja", "सड़क", "गड्ढ", "पुलिया", "खड़ंजा", "रास्ता"),
    ),
    (
        "electricity",
        ("transformer", "streetlight", "electric", "wire", "बिजली", "ट्रांसफार्मर", "स्ट्रीट लाइट"),
    ),
    (
        "health",
        ("hospital", "clinic", "fever", "medicine", "vaccine", "अस्पताल", "स्वास्थ्य", "दवा", "बुखार"),
    ),
)


@dataclass(frozen=True)
class MlClassificationResult:
    """Prediction from the trained bilingual NLP classifier."""

    category: str
    confidence: float
    department_name: str
    classifier_version: str


class BilingualNlpClassifier:
    """In-memory TF-IDF (word + char_wb) + LogisticRegression bilingual grievance classifier."""

    def __init__(self) -> None:
        texts = [text.lower() for text, _ in _TRAINING_DATA]
        labels = [label for _, label in _TRAINING_DATA]
        self._features = FeatureUnion(
            transformer_list=[
                (
                    "word",
                    TfidfVectorizer(ngram_range=(1, 2), token_pattern=r"[a-z0-9\u0900-\u097F]+"),
                ),
                ("char", TfidfVectorizer(analyzer="char_wb", ngram_range=(3, 5))),
            ]
        )
        x_train = self._features.fit_transform(texts)
        self._model = LogisticRegression(max_iter=500, C=3.0)
        self._model.fit(x_train, labels)
        self._classes: list[str] = [str(c) for c in self._model.classes_]

    def predict(self, description: str) -> MlClassificationResult:
        """Classify text using the ML pipeline with a deterministic keyword safety net."""
        cleaned = description.lower().strip()
        if not cleaned:
            return MlClassificationResult(
                category="general",
                confidence=0.35,
                department_name=CATEGORY_DEPARTMENT_MAP["general"],
                classifier_version="ml-tfidf-v1",
            )

        x_vec = self._features.transform([cleaned])
        probs = np.asarray(self._model.predict_proba(x_vec)[0], dtype=float)
        best_idx = int(np.argmax(probs))
        best_cat = self._classes[best_idx]
        best_conf = round(float(probs[best_idx]), 2)

        if best_conf < 0.30:
            for cat, kws in _RULE_FALLBACK_KEYWORDS:
                if any(kw in cleaned for kw in kws):
                    return MlClassificationResult(
                        category=cat,
                        confidence=0.60,
                        department_name=CATEGORY_DEPARTMENT_MAP[cat],
                        classifier_version="rule-fallback-v1",
                    )

        return MlClassificationResult(
            category=best_cat,
            confidence=best_conf,
            department_name=CATEGORY_DEPARTMENT_MAP.get(best_cat, "Panchayat Secretariat"),
            classifier_version="ml-tfidf-v1",
        )
