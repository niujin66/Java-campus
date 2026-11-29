export type ListingMode = '换物优先' | '低价转让' | '支持换物' | '技能换物'

export interface Listing {
  id: string
  title: string
  category: string
  subcategory: string
  price: number
  condition: string
  campus: string
  image: string
  images?: string[]
  imageTint: string
  seller: string
  sellerColor: string
  time: string
  mode: ListingMode
  description: string
  likes: number
  originalPrice?: number
  wish?: string
  isFeatured?: boolean
  urgent?: boolean
  handoffPoint?: string
  availableTime?: string
  batchId?: string
}

export interface Category {
  name: string
  icon: string
  subcategories: string[]
}

export const categories: Category[] = [
  { name: '数码电子', icon: 'laptop', subcategories: ['手机通讯', '平板电脑', '电脑笔记本', '耳机音响', '相机摄影', '电脑外设', '智能穿戴', '其他数码'] },
  { name: '教材资料', icon: 'book-open', subcategories: ['公共课教材', '专业课教材', '考研考公', '外语资料', '考试题库', '课外读物'] },
  { name: '宿舍生活', icon: 'lamp-desk', subcategories: ['台灯照明', '生活电器', '收纳整理', '床上用品', '餐厨用品', '装饰绿植'] },
  { name: '运动户外', icon: 'dumbbell', subcategories: ['球类器材', '健身用品', '户外装备', '运动鞋服', '游泳骑行'] },
  { name: '服饰鞋包', icon: 'shirt', subcategories: ['男装', '女装', '鞋靴', '背包箱包', '配饰'] },
  { name: '出行交通', icon: 'bike', subcategories: ['自行车', '骑行装备', '雨具', '出行用品'] },
  { name: '文创娱乐', icon: 'music', subcategories: ['乐器', '桌游', '模型手办', '摄影道具', '文具文创'] },
  { name: '其他闲置', icon: 'package', subcategories: ['生活杂物', '二手礼品', '其他'] },
]

export const campuses = ['全部校区', '新校区', '校本部', '铁道校区', '湘雅校区']

const image = (id: string, width = 960) => `https://images.unsplash.com/${id}?auto=format&fit=crop&w=${width}&q=85`

export const listings: Listing[] = [
  {
    id: 'ipad', title: 'iPad Air 5 64G · 星光色', category: '数码电子', subcategory: '平板电脑',
    price: 1680, originalPrice: 4799, condition: '九成新', campus: '新校区',
    image: image('photo-1544244015-0df4b3ffc6b0'), imageTint: '#eff3f7', seller: '林同学', sellerColor: '#b4c8df',
    time: '12分钟前', mode: '支持换物', likes: 86, isFeatured: true,
    wish: '可换 Kindle、运动相机等数码设备',
    description: '自用 iPad Air 5，64G Wi-Fi 星光色，屏幕和四角都保护得很好，附赠保护壳。可在新校区图书馆或宿舍楼下当面验机。优先考虑同校换物，也接受低价转让。',
  },
  {
    id: 'headphone', title: 'Sony WH-1000XM4 降噪耳机', category: '数码电子', subcategory: '耳机音响',
    price: 620, originalPrice: 1799, condition: '八成新', campus: '校本部',
    image: image('photo-1505740420928-5e560c06d30e'), imageTint: '#f0eee9', seller: '小周', sellerColor: '#f3ceb7',
    time: '35分钟前', mode: '低价转让', likes: 52,
    description: '学习自习用的降噪耳机，耳罩刚换新，功能正常，附收纳袋。可校本部食堂附近面交。',
  },
  {
    id: 'book', title: '高等数学同济第七版 上下册', category: '教材资料', subcategory: '公共课教材',
    price: 28, originalPrice: 89, condition: '八成新', campus: '新校区',
    image: image('photo-1497633762265-9d179a990aa6'), imageTint: '#f7efe5', seller: '阿哲', sellerColor: '#d4dbe9',
    time: '1小时前', mode: '换物优先', likes: 43,
    wish: '换概率论、离散数学或两本其他教材',
    description: '上下册齐全，有少量重点划线不影响使用。优先换概率论或离散数学相关教材。',
  },
  {
    id: 'camera', title: '富士 X100V 相机 · 黑色', category: '数码电子', subcategory: '相机摄影',
    price: 6950, originalPrice: 9799, condition: '九成新', campus: '铁道校区',
    image: image('photo-1516035069371-29a1b244cc32'), imageTint: '#e8ebea', seller: '摄影社·阿北', sellerColor: '#c2cad9',
    time: '2小时前', mode: '支持换物', likes: 128, isFeatured: true,
    wish: '可补差价交换索尼微单',
    description: '富士 X100V 黑色，镜头与屏幕完好，镜头盖、原盒都在。校内面交可试拍，诚心交流。',
  },
  {
    id: 'lamp', title: '米家护眼台灯 Pro · 亮度可调', category: '宿舍生活', subcategory: '台灯照明',
    price: 65, originalPrice: 179, condition: '九成新', campus: '新校区',
    image: image('photo-1507473885765-e6ed057f782c'), imageTint: '#f4f0eb', seller: '晨晨', sellerColor: '#f2d3b8',
    time: '3小时前', mode: '换物优先', likes: 37,
    wish: '想换宿舍收纳、桌面支架',
    description: '光线柔和，三档色温，晚上赶作业很方便。毕业清理宿舍，想换小收纳架，直接转让也可以。',
  },
  {
    id: 'bike', title: '捷安特 Escape 3 城市自行车', category: '出行交通', subcategory: '自行车',
    price: 420, originalPrice: 1398, condition: '八成新', campus: '校本部',
    image: image('photo-1485965120184-e220f721d03e'), imageTint: '#e7f1ec', seller: '许同学', sellerColor: '#b4d7c6',
    time: '4小时前', mode: '低价转让', likes: 76,
    description: '毕业处理，车况良好，刹车和变速正常。仅限校本部自提，随车送锁。',
  },
  {
    id: 'keyboard', title: '罗技 MX Keys Mini 无线键盘', category: '数码电子', subcategory: '电脑外设',
    price: 290, originalPrice: 699, condition: '九成新', campus: '新校区',
    image: image('photo-1587829741301-dc798b83add3'), imageTint: '#ebedf1', seller: '子航', sellerColor: '#c5ccdc',
    time: '5小时前', mode: '支持换物', likes: 48,
    wish: '可换蓝牙鼠标或同价位桌搭设备',
    description: '矮轴手感很不错，连接稳定，附充电线。可在中南大学新校区面交。',
  },
  {
    id: 'guitar', title: '雅马哈 F310 木吉他 · 含琴包', category: '文创娱乐', subcategory: '乐器',
    price: 310, originalPrice: 899, condition: '八成新', campus: '校本部',
    image: image('photo-1510915361894-db8b60106cb1'), imageTint: '#f4ecdf', seller: '安然', sellerColor: '#e7c9b0',
    time: '昨天', mode: '技能换物', likes: 39,
    wish: '接受摄影跟拍或基础剪辑服务交换',
    description: '适合初学者，弦已换新，附琴包与拨片。愿意用摄影/视频剪辑技能交换。',
  },
  {
    id: 'shoes', title: 'Nike Pegasus 40 跑鞋 42 码', category: '运动户外', subcategory: '运动鞋服',
    price: 160, originalPrice: 799, condition: '八成新', campus: '铁道校区',
    image: image('photo-1542291026-7eec264c27ff'), imageTint: '#f5e5e4', seller: '阿森', sellerColor: '#b5cce0',
    time: '昨天', mode: '低价转让', likes: 29,
    description: '跑步鞋穿过不到十次，尺码不太合适出掉，洗净后可试穿。',
  },
  {
    id: 'plant', title: '宿舍桌面绿植组合 · 3 盆', category: '宿舍生活', subcategory: '装饰绿植',
    price: 25, originalPrice: 68, condition: '状态良好', campus: '湘雅校区',
    image: image('photo-1416879595882-3373a0480b5b'), imageTint: '#e7eee5', seller: '小眠', sellerColor: '#bbd9c0',
    time: '昨天', mode: '支持换物', likes: 22,
    wish: '换文具、小摆件也可以',
    description: '绿萝、白掌和多肉，附陶瓷花盆。因为要实习搬宿舍，欢迎领养。',
  },
  {
    id: 'bag', title: '北面通勤双肩包 · 黑色', category: '服饰鞋包', subcategory: '背包箱包',
    price: 135, originalPrice: 489, condition: '九成新', campus: '新校区',
    image: image('photo-1553062407-98eeb64c6a62'), imageTint: '#e9e8e3', seller: '十七', sellerColor: '#d6c4b7',
    time: '2天前', mode: '低价转让', likes: 25,
    description: '大容量，放 16 英寸笔记本没有问题，防泼水，拉链完好。',
  },
  {
    id: 'monitor', title: '戴尔 24 寸 1080P 显示器', category: '数码电子', subcategory: '电脑外设',
    price: 310, originalPrice: 899, condition: '八成新', campus: '新校区',
    image: image('photo-1527443224154-c4a3942d3acf'), imageTint: '#e4e9eb', seller: '野格', sellerColor: '#ccd9df',
    time: '2天前', mode: '换物优先', likes: 58,
    wish: '可换 1T SSD 或键鼠套装',
    description: '屏幕无坏点，支架和电源线齐全。宿舍自取，优先换数码配件。',
  },
]
