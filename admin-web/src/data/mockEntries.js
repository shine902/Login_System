import { formatDateTime, toDateKey } from '../utils/formatters'

const names = [
  '张晨',
  '李明',
  '王芳',
  '赵强',
  '陈雪',
  '刘洋',
  '周敏',
  '吴昊',
  '徐静',
  '孙磊',
  '胡悦',
  '朱凯',
  '高宁',
  '林哲',
  '何雨',
  '郭航',
  '马骁',
  '罗佳',
  '梁宇',
  '宋琪'
]

const idCards = [
  '110101199001011234',
  '320102198805126718',
  '330106199203174526',
  '440106198711203315',
  '510107199506082849',
  '370102199109154412',
  '420106198912263728',
  '610102199404196634',
  '350203199011083519',
  '430104199607214427',
  '120101198603112816',
  '500103199310072438',
  '210102199202181229',
  '340104198810301637',
  '450103199508241925',
  '530102199112093315',
  '130102198909174424',
  '410105199304222718',
  '310115199610163129',
  '220102198712053236'
]

const reasons = ['应急局考试', '外来宾客', '施工后勤人员']

const sources = [
  '微信小程序',
  '微信小程序',
  '微信小程序',
  '人工补录'
]

function createEntry(index, now) {
  const time = new Date(now.getTime() - index * 3.45 * 60 * 60 * 1000)
  const reasonName = reasons[index % reasons.length]
  const day = toDateKey(time).replaceAll('-', '')

  return {
    entryId: `E${day}${String(index + 1).padStart(4, '0')}`,
    name: names[index % names.length],
    idCardNo: idCards[index % idCards.length],
    reasonName,
    entryTime: formatDateTime(time),
    entryTimestamp: time.getTime(),
    entryTimeIso: time.toISOString(),
    source: sources[index % sources.length],
    createdAt: time.toISOString()
  }
}

const now = new Date()
export const mockEntries = Array.from({ length: 46 }, (_, index) =>
  createEntry(index, now)
)

export function createMockSummary(entries) {
  const nowDate = new Date()
  const todayKey = toDateKey(nowDate)
  const weekStart = new Date(nowDate.getFullYear(), nowDate.getMonth(), nowDate.getDate())
  weekStart.setDate(weekStart.getDate() - 6)

  return {
    total: entries.length,
    today: entries.filter((entry) => toDateKey(entry.entryTimestamp) === todayKey).length,
    thisWeek: entries.filter((entry) => new Date(entry.entryTimestamp) >= weekStart).length
  }
}