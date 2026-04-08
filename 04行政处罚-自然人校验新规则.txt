var subject = "lyremote Java Script log";
var log = new org.pentaho.di.core.logging.LogChannel(subject);
var error = '';
var now = new Date();
var longTermDateStr = "2099/12/31"; 
var cqzt = 0;

// --- 1. 获取并初始化基础字段 ---
var wsh = (CF_WSH.getString() == null) ? "" : ("" + CF_WSH.getString());
var yj = (CF_YJ.getString() == null) ? "" : ("" + CF_YJ.getString());
var zjlx = (CF_XDR_ZJLX.getString() == null) ? "" : ("" + CF_XDR_ZJLX.getString());
var zjhm = (CF_XDR_ZJHM.getString() == null) ? "" : ("" + CF_XDR_ZJHM.getString());
var xdrmc = (CF_XDR_MC.getString() == null) ? "" : ("" + CF_XDR_MC.getString());

var lenWSH = getLength(wsh);
var lenYJ = getLength(yj);

// --- 2. 相对人基础信息校验 ---
if (xdrmc == "") {
    error += '相对人名称不能为空;'; cqzt = 2;
} else if (xdrmc.length < 2 || xdrmc.length > 4) { 
    error += '相对人名称(自然人)长度疑似有误;'; cqzt = 2;
}

if (zjlx == "") {
    error += '相对人证件类型不能为空;'; cqzt = 2;
}

if (zjhm == "") {
    error += '相对人证件号码不能为空;'; cqzt = 2;
} else if (zjlx == '身份证' && !checkIdNumberValid(zjhm)) {
    error += '相对人身份证号码校验失败;'; cqzt = 2;
}

// --- 3. 排除性校验 ---
var shxym = (CF_XDR_SHXYM.getString() == null) ? "" : ("" + CF_XDR_SHXYM.getString());
if (shxym != "") {
    error += '自然人数据中不应包含统一社会信用代码;'; cqzt = 2;
}

// --- 4. 处罚决定书文号校验 ---
if (wsh == '') {
    error += '处罚决定书文号不能为空;'; cqzt = 2;
} else {
    if (lenWSH > 64) { error += '处罚决定书文号长度超过64字节;'; cqzt = 2; }
    if (/[立告不]/.test(wsh)) { error += '处罚文书号不能包含立、告、不字;'; cqzt = 2; }
    if (/[*]|test|null/.test(wsh.toLowerCase())) { error += '处罚文书号包含非法测试字符;'; cqzt = 2; }
}

// --- 5. 处罚依据校验 ---
// 1. 先处理 null 值的安全转换
var yj_str = (yj == null) ? "" : yj.toString();

// 2. 计算真实的字节长度 (假设数据库是 UTF-8 编码，每个中文占 3 字节)
// 如果是 GBK 编码，把 "000" 改成 "00"
var actualByteLen = yj_str.replace(/[^\x00-\xff]/g, "000").length;

if (yj_str == '') {
    error += '处罚依据不能为空;'; 
    cqzt = 2;
} else if (actualByteLen > 2048) {
    // 增加一个调试信息，看看它到底算出来是多少
    error += '处罚依据长度超过2048字节(当前:' + actualByteLen + ');'; 
    cqzt = 2;
}

// --- 6. 业务分类校验 ---
var sxyzcd = (CF_SXYZCDFL.getString() == null) ? "" : ("" + CF_SXYZCDFL.getString());
if (!/^[123]$/.test(sxyzcd)) { error += '失信严重程度分类需为1,2,3;'; cqzt = 2; }

var sfjycf = (CF_SFJYCF.getString() == null) ? "" : ("" + CF_SFJYCF.getString());
if (sfjycf == '') { error += '是否简易处罚不能为空;'; cqzt = 2; }

// --- 7. 核心日期逻辑校验 ---
if (CF_JDRQ.getDate() == null) {
    error += '处罚决定日期不能为空;'; cqzt = 2;
} else {
    var cfjdrq = new Date(dateFormat(new Date(CF_JDRQ.getDate())));
    if (CF_YXQ.getDate() != null) {
        var cfyxq = new Date(dateFormat(new Date(CF_YXQ.getDate())));
        if (dateFormat(cfyxq) != longTermDateStr && cfyxq < cfjdrq) {
            error += '处罚有效期不能小于处罚决定日期;'; cqzt = 2;
        }
    }
}

// --- 8. 类别与金额校验 ---
var cflb = (CF_CFLB.getString() == null) ? "" : ("" + CF_CFLB.getString());
if (cflb != "") {
    var fk_amt = (CF_NR_FK.getBigNumber() == null) ? 0 : Number(CF_NR_FK.getBigNumber());
    var wfff_amt = (CF_NR_WFFF.getBigNumber() == null) ? 0 : Number(CF_NR_WFFF.getBigNumber());
    if (cflb.indexOf('罚款') > -1 && fk_amt <= 0) { error += '处罚类别包含罚款时,金额应大于0;'; cqzt = 2; }
    if (/(没收违法|没收非法)/.test(cflb) && wfff_amt <= 0) { error += '处罚类别包含没收所得时,金额应大于0;'; cqzt = 2; }
}

if (cqzt == 0) cqzt = 1;

// --- 工具函数区 ---

function dateFormat(date) {
    return date.getFullYear() + '/' + (date.getMonth() + 1) + '/' + date.getDate();
}

function getLength(str) {
    if (str == null || str == "") return 0;
    var unicodeLen = 0;
    for (var i = 0; i < str.length; i++) {
        unicodeLen += (str.charCodeAt(i) > 127 ? 2 : 1);
    }
    return unicodeLen;
}

// 新身份证校验逻辑
function checkIdNumberValid(idcard){
    var num = "" + idcard;
    num = num.toUpperCase();
    var len = num.length;
    if(len == 0) return true;

    if (!(/(^\d{15}$)|(^\d{17}([0-9]|X)$)/.test(num))){
        log.logMinimal("身份证位数校验失败: " + num);
        return false;
    }

    var aCity= {11:"北京",12:"天津",13:"河北",14:"山西",15:"内蒙古",21:"辽宁",22:"吉林",23:"黑龙江",31:"上海",
                32:"江苏",33:"浙江",34:"安徽",35:"福建",36:"江西",37:"山东",41:"河南",42:"湖北",43:"湖南",
                44:"广东",45:"广西",46:"海南",50:"重庆",51:"四川",52:"贵州",53:"云南",54:"西藏",61:"陕西",
                62:"甘肃",63:"青海",64:"宁夏",65:"新疆",71:"台湾",81:"香港",82:"澳门",91:"国外"}

    if(aCity[parseInt(num.substr(0,2))] == null){
        log.logMinimal("地区校验失败: " + num);
        return false;
    }

    if (len == 15){
        var re = /^(\d{6})(\d{2})(\d{2})(\d{2})(\d{3})$/;
        var arrSplit = num.match(re);
        var dtmBirth = new Date('19' + arrSplit[2] + '/' + arrSplit[3] + '/' + arrSplit[4]);
        var bGoodDay = (dtmBirth.getYear() == Number(arrSplit[2])) && ((dtmBirth.getMonth() + 1) == Number(arrSplit[3])) && (dtmBirth.getDate() == Number(arrSplit[4]));  
        if (!bGoodDay){
            log.logMinimal("15位身份证日期校验失败: " + num);
            return false;
        }
    }
    
    if (len == 18){
        var re = /^(\d{6})(\d{4})(\d{2})(\d{2})(\d{3})([0-9]|X)$/;
        var arrSplit = num.match(re);
        // 调用补充的日期校验函数
        var bGoodDay = isValidDate(arrSplit[2], arrSplit[3], arrSplit[4]);
        if (!bGoodDay){
            log.logMinimal("18位身份证日期校验失败: " + num);
            return false;
        } else {
            var arrInt = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
            var arrCh = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'];
            var nTemp = 0;
            for(var i = 0; i < 17; i ++){
                nTemp += num.substr(i, 1) * arrInt[i];
            }
            if (arrCh[nTemp % 11] != num.substr(17, 1)){
                log.logMinimal("校验码校验失败: " + num);
                return false;
            }
        }
    }
    return true;
}

// 补充 isValidDate 函数，解决原函数逻辑缺失问题
function isValidDate(y, m, d) {
    y = Number(y); m = Number(m); d = Number(d);
    var date = new Date(y, m - 1, d);
    return (date.getFullYear() == y && (date.getMonth() + 1) == m && date.getDate() == d);
}

function CheckSocialCreditCode(Code) {
    var cStr = "" + Code;
    if (cStr.length != 18) return false;
    var str = '0123456789ABCDEFGHJKLMNPQRTUWXY';
    var total = 0;
    var weightedfactors = [1, 3, 9, 27, 19, 26, 16, 17, 20, 29, 25, 13, 8, 24, 10, 30, 28];
    for (var i = 0; i < 17; i++) {
        var index = str.indexOf(cStr.charAt(i));
        if (index == -1) return false;
        total += index * weightedfactors[i];
    }
    var logiccheckcode = (31 - total % 31) % 31;
    return str.split('')[logiccheckcode] == cStr.charAt(17);
}