import { LANGS, I18N } from '../../lib/i18n';
import { MOUNTAINS } from '../../data/mountains';
import { HIDDEN } from '../../data/hidden';
import { SEASONAL, SEASONAL_DEFAULT } from '../../data/seasonal';
import { TEMPLE_QUERY } from '../../data/temple-map';
import temples from '../../data/temples.json';
import { PROV_LABEL } from '../../lib/provinces';
export const catalog = { languages: LANGS, strings: I18N, mountains: MOUNTAINS, hidden: HIDDEN,
  seasons: SEASONAL, defaultSeason: SEASONAL_DEFAULT, templeMap: TEMPLE_QUERY, temples, provinces: PROV_LABEL };
