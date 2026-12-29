"""Independent Lit preferences, initialized from AuraSync's Line choices."""
import json
import re
from pathlib import Path

DEFAULTS = {
    'edge_mode': 'Line', 'line_enabled': True,
    'line_color_mode': 'Auto', 'line_color': '#7ddcff',
    'line_count': 1, 'line_span': 18, 'line_speed': 100,
    'line_glow': 22, 'line_thickness': 4,
    'line_direction': 'Clockwise', 'line_intensity': 90,
    'line_audio_reactivity': True, 'line_audio_sensitivity': 100,
}
PATH = Path.home() / 'AppData' / 'Roaming' / 'Lit' / 'settings.json'
PREVIOUS_PATH = Path.home() / 'AppData' / 'Roaming' / 'AuraLine' / 'settings.json'
OLD_PATH = Path.home() / 'AppData' / 'Roaming' / 'AuraSync' / 'settings.json'
RANGES = {'line_count': (1, 2), 'line_span': (5, 45), 'line_speed': (20, 200),
          'line_glow': (5, 65), 'line_thickness': (2, 12),
          'line_intensity': (5, 100), 'line_audio_sensitivity': (0, 200)}
CHOICES = {'edge_mode': ('Off', 'Line'), 'line_color_mode': ('Auto', 'Custom'),
           'line_direction': ('Clockwise', 'Counterclockwise')}


def validated(data):
    if not isinstance(data, dict):
        return DEFAULTS.copy()
    result = DEFAULTS.copy()
    for key, default in DEFAULTS.items():
        value = data.get(key, default)
        if key in RANGES:
            if type(value) is int:
                low, high = RANGES[key]
                result[key] = max(low, min(high, value))
        elif key in CHOICES:
            if value in CHOICES[key]:
                result[key] = value
        elif key == 'line_color':
            if isinstance(value, str) and re.fullmatch(r'#[0-9a-fA-F]{6}', value):
                result[key] = value
        elif key == 'line_audio_reactivity':
            if type(value) is bool:
                result[key] = value
    result['line_enabled'] = result['edge_mode'] == 'Line'
    return result


def load():
    source = next((path for path in (PATH, PREVIOUS_PATH, OLD_PATH) if path.exists()), PATH)
    try:
        if source.stat().st_size > 65536:
            return DEFAULTS.copy()
        data = json.loads(source.read_text(encoding='utf-8'))
        settings = validated(data)
        if source == OLD_PATH:
            # Copy appearance and motion, but start this independent app in Line mode.
            settings['edge_mode'] = 'Line'
            settings['line_enabled'] = True
        return settings
    except (OSError, ValueError, TypeError):
        return DEFAULTS.copy()


def save(data):
    PATH.parent.mkdir(parents=True, exist_ok=True)
    temp = PATH.with_suffix('.tmp')
    temp.write_text(json.dumps(validated(data), indent=2), encoding='utf-8')
    temp.replace(PATH)
