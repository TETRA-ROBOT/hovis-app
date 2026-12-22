package io.github.tetrarobot.hovis.lite

/**
 * HOVIS Lite (20 DOF) joints: servo ID, part and limits in degrees (HOVIS Lite assembly manual and
 * DR-SIM humanoid_20.dhf, as in hovis-studio's humanoid-20 kit).
 */
object LiteJoints {
    enum class Group { ARM, LEG, BODY, OTHER }

    class Joint(val id: Int, val group: Group, val nameKo: String, val nameEn: String, val min: Double, val max: Double) {
        fun clamp(deg: Double) = deg.coerceIn(min, max)
        fun name(korean: Boolean) = if (korean) nameKo else nameEn
    }

    val ALL: List<Joint> = listOf(
        Joint(0, Group.ARM, "오른팔 어깨 앞뒤", "R shoulder pitch", -150.0, 150.0),
        Joint(1, Group.ARM, "오른팔 어깨 옆", "R shoulder roll", -115.0, 95.0),
        Joint(2, Group.ARM, "오른팔 팔꿈치", "R elbow", -115.0, 50.0),
        Joint(3, Group.ARM, "왼팔 어깨 앞뒤", "L shoulder pitch", -150.0, 150.0),
        Joint(4, Group.ARM, "왼팔 어깨 옆", "L shoulder roll", -95.0, 115.0),
        Joint(5, Group.ARM, "왼팔 팔꿈치", "L elbow", -50.0, 115.0),
        Joint(6, Group.LEG, "오른 엉덩이 옆", "R hip roll", -100.0, 50.0),
        Joint(7, Group.LEG, "오른 엉덩이 앞뒤", "R hip pitch", -150.0, 105.0),
        Joint(8, Group.LEG, "오른 무릎", "R knee", -150.0, 10.0),
        Joint(9, Group.LEG, "오른 발목 앞뒤", "R ankle pitch", -100.0, 100.0),
        Joint(10, Group.LEG, "오른 발목 옆", "R ankle roll", -90.0, 90.0),
        Joint(11, Group.LEG, "왼 엉덩이 옆", "L hip roll", -50.0, 100.0),
        Joint(12, Group.LEG, "왼 엉덩이 앞뒤", "L hip pitch", -105.0, 150.0),
        Joint(13, Group.LEG, "왼 무릎", "L knee", -10.0, 150.0),
        Joint(14, Group.LEG, "왼 발목 앞뒤", "L ankle pitch", -100.0, 100.0),
        Joint(15, Group.LEG, "왼 발목 옆", "L ankle roll", -90.0, 90.0),
        Joint(16, Group.LEG, "오른 허벅지 돌리기", "R hip yaw", -80.0, 90.0),
        Joint(17, Group.LEG, "왼 허벅지 돌리기", "L hip yaw", -90.0, 90.0),
        Joint(18, Group.BODY, "머리 돌리기", "Head pan", -100.0, 100.0),
        Joint(19, Group.BODY, "허리 숙이기", "Waist bend", -85.0, 10.0),
    )

    val ARM_IDS = listOf(0, 1, 2, 3, 4, 5)
    const val HEAD_ID = 18

    fun joint(id: Int): Joint = ALL.firstOrNull { it.id == id } ?: Joint(id, Group.OTHER, "서보 $id", "Servo $id", -160.0, 160.0)

    fun clamp(id: Int, deg: Double): Double = joint(id).clamp(deg)
}
