"""Bilingual (Hindi/English/Hinglish) NLP classifier with calibrated confidence & secondary tags."""

import json
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path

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
}

_SEED_FALLBACK_DATA: tuple[tuple[str, str], ...] = (
    ("water", "Ward handpump broken and no drinking water in tap pipeline"),
    ("water", "वार्ड का हैंडपंप खराब है और नल से गंदा पानी आ रहा है"),
    ("water", "nal toot gaya hai aur pani ki supply band hai"),
    ("sanitation", "Open drain clogged and garbage not collected"),
    ("sanitation", "नाली जाम है और मोहल्ले में कूड़ा कचरा फैला है"),
    ("sanitation", "naali jaam hai aur kachra nahi uth raha"),
    ("roads", "Large potholes on main village road and culvert broken"),
    ("roads", "मुख्य सड़क पर गड्ढे हैं और पुलिया टूट गई है"),
    ("roads", "sadak tuti hai aur kharanja par jalbharav hai"),
    ("electricity", "Electricity transformer sparked and live wire hanging"),
    ("electricity", "बिजली का ट्रांसफार्मर जल गया है और स्ट्रीट लाइट बंद है"),
    ("electricity", "bijli ka taar toot kar latak raha hai"),
    ("health", "Primary health clinic closed and mosquito fogging needed"),
    ("health", "अस्पताल में बुखार की दवाई नहीं मिल रही"),
    ("health", "aspatal band hai aur dawai nahi mil rahi"),
    ("general", "Ration card update, MGNREGA wage, and old age pension pending"),
    ("general", "राशन कार्ड और वृद्धावस्था पेंशन का काम लंबित है"),
    ("general", "ration card aur pension ka kaam ruka hai"),
)

_RULE_FALLBACK_KEYWORDS: tuple[tuple[str, tuple[str, ...]], ...] = (
    (
        "water",
        (
            "water",
            "handpump",
            "hand pump",
            "pipeline",
            "tap",
            "borewell",
            "tank",
            "tubewell",
            "pani",
            "nal",
            "tanki",
            "पानी",
            "पेयजल",
            "हैंडपंप",
            "नल",
            "पाइपलाइन",
            "बोरवेल",
            "टंकी",
        ),
    ),
    (
        "sanitation",
        (
            "drain",
            "garbage",
            "sanitation",
            "toilet",
            "sewer",
            "waste",
            "sludge",
            "naali",
            "kachra",
            "kooda",
            "sauchalay",
            "नाली",
            "कचरा",
            "कूड़ा",
            "गंदगी",
            "शौचालय",
            "सफाई",
        ),
    ),
    (
        "roads",
        (
            "road",
            "pothole",
            "culvert",
            "bridge",
            "kharanja",
            "slush",
            "waterlogged",
            "sadak",
            "puliya",
            "kharaja",
            "gaddhe",
            "सड़क",
            "गड्ढे",
            "खड़ंजा",
            "पुलिया",
            "जलभराव",
        ),
    ),
    (
        "electricity",
        (
            "electric",
            "transformer",
            "wire",
            "streetlight",
            "voltage",
            "power",
            "pole",
            "bijli",
            "taar",
            "khambha",
            "बिजली",
            "ट्रांसफार्मर",
            "तार",
            "स्ट्रीट लाइट",
            "वोल्टेज",
            "खंभे",
        ),
    ),
    (
        "health",
        (
            "health",
            "clinic",
            "doctor",
            "medicine",
            "hospital",
            "vaccination",
            "fogging",
            "anganwadi",
            "dengue",
            "malaria",
            "diarrhea",
            "aspatal",
            "dawai",
            "machhar",
            "स्वास्थ्य",
            "अस्पताल",
            "दवाई",
            "टीकाकरण",
            "आंगनवाड़ी",
            "बुखार",
        ),
    ),
)


@dataclass(frozen=True)
class ClassificationPrediction:
    """Category prediction with confidence, secondary multi-issue candidates & department target."""

    category: str
    confidence: float
    department_name: str
    classifier_version: str
    secondary_categories: list[str] = field(default_factory=list)
    rule_hits: list[str] = field(default_factory=list)


def _load_training_pairs(train_path: str | None) -> list[tuple[str, str]]:
    pairs: list[tuple[str, str]] = []
    if train_path:
        path = Path(train_path)
        if path.exists():
            for line in path.read_text(encoding="utf-8").splitlines():
                line = line.strip()
                if not line:
                    continue
                row = json.loads(line)
                cat = str(row.get("category", "")).strip().lower()
                text = unicodedata.normalize("NFC", str(row.get("text", ""))).strip()
                if cat in CATEGORY_DEPARTMENT_MAP and text:
                    pairs.append((cat, text))
    if not pairs:
        pairs = list(_SEED_FALLBACK_DATA)
    return pairs


class BilingualNlpClassifier:
    """Word + character n-gram TF-IDF LogisticRegression trained on bilingual+Hinglish data."""

    def __init__(
        self, train_path: str | None = "../data/classifier/complaints_train.jsonl"
    ) -> None:
        training_pairs = _load_training_pairs(train_path)
        texts = [text for _, text in training_pairs]
        labels = [cat for cat, _ in training_pairs]

        self._vectorizer = FeatureUnion(
            [
                (
                    "word",
                    TfidfVectorizer(
                        ngram_range=(1, 2),
                        lowercase=True,
                        sublinear_tf=True,
                        token_pattern=r"(?u)\b[a-zA-Z0-9\u0900-\u097F]+\b",
                    ),
                ),
                (
                    "char",
                    TfidfVectorizer(
                        analyzer="char_wb",
                        ngram_range=(3, 5),
                        lowercase=True,
                        sublinear_tf=True,
                    ),
                ),
            ]
        )
        features = self._vectorizer.fit_transform(texts)
        self._model = LogisticRegression(max_iter=600, C=3.0)
        self._model.fit(features, labels)
        self._classes = list(self._model.classes_)

    def predict(self, description: str) -> ClassificationPrediction:
        """Predict primary category, confidence, secondary issues, and mapped department."""
        cleaned = unicodedata.normalize("NFC", description).strip()
        lower = cleaned.lower()

        features = self._vectorizer.transform([cleaned])
        probs = self._model.predict_proba(features)[0]
        ranked_idx = np.argsort(-probs)
        best_idx = int(ranked_idx[0])
        best_cat = str(self._classes[best_idx])
        best_prob = float(probs[best_idx])

        secondary: list[str] = []
        for idx in ranked_idx[1:3]:
            cand_prob = float(probs[int(idx)])
            cand_cat = str(self._classes[int(idx)])
            if cand_prob >= 0.24 and cand_cat != best_cat:
                secondary.append(cand_cat)

        rule_matched_cats: list[str] = []
        matched_keywords: list[str] = []
        for cat, keywords in _RULE_FALLBACK_KEYWORDS:
            hits = [kw for kw in keywords if kw in lower]
            if hits:
                rule_matched_cats.append(cat)
                matched_keywords.extend(hits[:2])

        for rule_cat in rule_matched_cats:
            if rule_cat != best_cat and rule_cat not in secondary:
                secondary.append(rule_cat)

        if best_prob < 0.30 and rule_matched_cats:
            fallback_cat = rule_matched_cats[0]
            return ClassificationPrediction(
                category=fallback_cat,
                confidence=round(max(0.55, best_prob), 4),
                department_name=CATEGORY_DEPARTMENT_MAP[fallback_cat],
                classifier_version="rule-fallback-v1",
                secondary_categories=[c for c in secondary if c != fallback_cat][:2],
                rule_hits=matched_keywords[:5],
            )

        return ClassificationPrediction(
            category=best_cat,
            confidence=round(best_prob, 4),
            department_name=CATEGORY_DEPARTMENT_MAP.get(best_cat, "Panchayat Secretariat"),
            classifier_version="ml-tfidf-v1",
            secondary_categories=secondary[:2],
            rule_hits=matched_keywords[:5],
        )
