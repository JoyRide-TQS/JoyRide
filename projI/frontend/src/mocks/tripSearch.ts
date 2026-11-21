/*
 * MOCK DATA, only for designing the trip search page (SCRUM-58) before it is connected to the backend.
 * Synthetic names and values. Replace with GET /api/v1/trips (and real hub and company lists) when connecting.
 */
import type { CompanyOption, HubOption, TripSearchResult } from '../types/trip'

export const MOCK_HUBS: HubOption[] = [
  { name: 'Hub Ria', address: 'Canal Central, Aveiro' },
  { name: 'Hub Centro', address: 'Praça do Peixe, Aveiro' },
  { name: 'Hub Estação', address: 'Largo da Estação, Aveiro' },
  { name: 'Hub Praia', address: 'Praia da Barra, Ílhavo' },
  { name: 'Hub Costa Nova', address: 'Avenida José Estêvão, Costa Nova' },
]

export const MOCK_COMPANIES: CompanyOption[] = [
  { id: '00000000-0000-4000-8000-00000000000a', name: 'Company A' },
  { id: '00000000-0000-4000-8000-00000000000b', name: 'Company B' },
  { id: '00000000-0000-4000-8000-00000000000c', name: 'Company C' },
]

/** An instant `days` from today at `hour`:`minute` (local time; good enough for mock data). */
function at(days: number, hour: number, minute = 0): string {
  const date = new Date()
  date.setDate(date.getDate() + days)
  date.setHours(hour, minute, 0, 0)
  return date.toISOString()
}

const trips: TripSearchResult[] = [
  {
    id: 'mock-1',
    title: 'Ria by boat: the canals of Aveiro',
    companyName: 'Company A',
    vehicleType: 'MOLICEIRO',
    departurePoint: 'Hub Ria',
    startTime: at(0, 17),
    durationMinutes: 45,
    price: 15,
    seatsLeft: 12,
    full: false,
  },
  {
    id: 'mock-2',
    title: 'Old town ride with stops at the Art Nouveau houses',
    companyName: 'Company A',
    vehicleType: 'TUKTUK',
    departurePoint: 'Hub Centro',
    startTime: at(1, 10),
    durationMinutes: 90,
    price: 25,
    seatsLeft: 2,
    full: false,
  },
  {
    id: 'mock-3',
    title: 'City train tour',
    companyName: 'Company B',
    vehicleType: 'TOURIST_TRAIN',
    departurePoint: 'Hub Estação',
    startTime: at(1, 11, 30),
    durationMinutes: 60,
    price: 8.5,
    seatsLeft: 20,
    full: false,
  },
  {
    id: 'mock-4',
    title: 'Sunset tuk-tuk to the lighthouse',
    companyName: 'Company B',
    vehicleType: 'TUKTUK',
    departurePoint: 'Hub Praia',
    startTime: at(2, 18),
    durationMinutes: 75,
    price: 30,
    seatsLeft: 0,
    full: true,
  },
  {
    id: 'mock-5',
    title: 'Kart circuit by the dunes',
    companyName: 'Company C',
    vehicleType: 'KART',
    departurePoint: 'Hub Costa Nova',
    startTime: at(3, 15),
    durationMinutes: 30,
    price: 20,
    seatsLeft: 6,
    full: false,
  },
  {
    id: 'mock-6',
    title: 'Moliceiro to the salt pans',
    companyName: 'Company C',
    vehicleType: 'MOLICEIRO',
    departurePoint: 'Hub Ria',
    startTime: at(3, 10),
    durationMinutes: 120,
    price: 22,
    seatsLeft: 15,
    full: false,
  },
  {
    id: 'mock-7',
    title: 'Striped houses of Costa Nova by tuk-tuk',
    companyName: 'Company A',
    vehicleType: 'TUKTUK',
    departurePoint: 'Hub Costa Nova',
    startTime: at(5, 14),
    durationMinutes: 60,
    price: 18,
    seatsLeft: 3,
    full: false,
  },
  {
    id: 'mock-8',
    title: 'Morning train through the university campus',
    companyName: 'Company B',
    vehicleType: 'TOURIST_TRAIN',
    departurePoint: 'Hub Centro',
    startTime: at(6, 9, 30),
    durationMinutes: 50,
    price: 7,
    seatsLeft: 30,
    full: false,
  },
]

/** Soonest first, like the API. */
export const MOCK_TRIPS = trips.sort((a, b) => a.startTime.localeCompare(b.startTime))
