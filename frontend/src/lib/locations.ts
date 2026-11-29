import type { Country, Location } from "./api/types";

export type Subdivision = { code: Location; name: string };

const list = (country: Country, entries: string) =>
  entries.split("|").map((entry) => {
    const [code, name] = entry.split(":");
    return { code: `${country}-${code}`, name };
  });

/**
 * ISO 3166-2 subdivisions of the supported countries (states, French metropolitan regions), in their local names.
 * The API contract has no list endpoint, so the web app ships them.
 */
export const SUBDIVISIONS: Record<Country, Subdivision[]> = {
  BR: list(
    "BR",
    "AC:Acre|AL:Alagoas|AP:Amapá|AM:Amazonas|BA:Bahia|CE:Ceará|DF:Distrito Federal|ES:Espírito Santo|GO:Goiás|MA:Maranhão|MT:Mato Grosso|MS:Mato Grosso do Sul|MG:Minas Gerais|PA:Pará|PB:Paraíba|PR:Paraná|PE:Pernambuco|PI:Piauí|RJ:Rio de Janeiro|RN:Rio Grande do Norte|RS:Rio Grande do Sul|RO:Rondônia|RR:Roraima|SC:Santa Catarina|SP:São Paulo|SE:Sergipe|TO:Tocantins",
  ),
  FR: list(
    "FR",
    "ARA:Auvergne-Rhône-Alpes|BFC:Bourgogne-Franche-Comté|BRE:Bretagne|CVL:Centre-Val de Loire|20R:Corse|GES:Grand Est|HDF:Hauts-de-France|IDF:Île-de-France|NOR:Normandie|NAQ:Nouvelle-Aquitaine|OCC:Occitanie|PDL:Pays de la Loire|PAC:Provence-Alpes-Côte d’Azur",
  ),
  US: list(
    "US",
    "AL:Alabama|AK:Alaska|AZ:Arizona|AR:Arkansas|CA:California|CO:Colorado|CT:Connecticut|DE:Delaware|DC:District of Columbia|FL:Florida|GA:Georgia|HI:Hawaii|ID:Idaho|IL:Illinois|IN:Indiana|IA:Iowa|KS:Kansas|KY:Kentucky|LA:Louisiana|ME:Maine|MD:Maryland|MA:Massachusetts|MI:Michigan|MN:Minnesota|MS:Mississippi|MO:Missouri|MT:Montana|NE:Nebraska|NV:Nevada|NH:New Hampshire|NJ:New Jersey|NM:New Mexico|NY:New York|NC:North Carolina|ND:North Dakota|OH:Ohio|OK:Oklahoma|OR:Oregon|PA:Pennsylvania|RI:Rhode Island|SC:South Carolina|SD:South Dakota|TN:Tennessee|TX:Texas|UT:Utah|VT:Vermont|VA:Virginia|WA:Washington|WV:West Virginia|WI:Wisconsin|WY:Wyoming",
  ),
};

export function countryOf(location: Location): Country | undefined {
  const country = location.split("-")[0];
  return country in SUBDIVISIONS ? (country as Country) : undefined;
}

export function subdivisionName(location: Location): string | undefined {
  const country = countryOf(location);
  return country && SUBDIVISIONS[country].find((s) => s.code === location)?.name;
}

/** "São Paulo, Brazil", from a subdivision code and the localized country name. */
export function locationLabel(location: Location, countryName: (code: Country) => string): string {
  const country = countryOf(location);
  if (!country) return location;
  const name = subdivisionName(location);
  return name ? `${name}, ${countryName(country)}` : countryName(country);
}
