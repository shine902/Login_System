import writeExcelFile from 'write-excel-file/browser'
import { formatDateTime } from './formatters'

function createFileName() {
  const stamp = formatDateTime(new Date())
    .replaceAll('-', '')
    .replaceAll(':', '')
    .replace(' ', '_')
  return `入场记录_${stamp}.xlsx`
}

function headerCell(value) {
  return {
    value,
    type: String,
    fontWeight: 'bold',
    backgroundColor: '#E1F2EF',
    textColor: '#0A5B55',
    align: 'center',
    borderColor: '#CADDD8',
    borderStyle: 'thin'
  }
}

function textCell(value) {
  return {
    value: value || '',
    type: String,
    format: '@',
    borderColor: '#E2E8E5',
    borderStyle: 'thin'
  }
}

export async function exportEntriesToExcel(entries) {
  const sheetData = [
    [
      headerCell('序号'),
      headerCell('记录编号'),
      headerCell('姓名'),
      headerCell('身份证号'),
      headerCell('入场事由'),
      headerCell('入场时间'),
      headerCell('数据来源')
    ],
    ...entries.map((entry, index) => [
      {
        value: index + 1,
        type: Number,
        align: 'center',
        borderColor: '#E2E8E5',
        borderStyle: 'thin'
      },
      textCell(entry.entryId),
      textCell(entry.name),
      textCell(entry.idCardNo),
      textCell(entry.reasonName || '未填写'),
      textCell(entry.entryTime || formatDateTime(entry.entryTimestamp)),
      textCell(entry.source)
    ])
  ]

  await writeExcelFile(
    sheetData,
    {
      sheet: '入场记录',
      columns: [
        { width: 8 },
        { width: 20 },
        { width: 12 },
        { width: 22 },
        { width: 18 },
        { width: 22 },
        { width: 16 }
      ],
      stickyRowsCount: 1,
      showGridLines: false
    },
    {
      fontFamily: 'Microsoft YaHei',
      fontSize: 10
    }
  ).toFile(createFileName())
}