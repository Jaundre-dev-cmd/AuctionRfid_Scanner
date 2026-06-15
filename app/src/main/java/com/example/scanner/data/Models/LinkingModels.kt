package vet.buffalo.scanner.data

import com.google.gson.annotations.SerializedName

/**
 * Represents the information of a parent animal (usually the mother)
 * to be embedded in a calf's scan record.
 */
data class ParentInfo(
    @SerializedName("rfid") 
    val rfid: String?,
    
    @SerializedName("sex") 
    val sex: String?,
    
    @SerializedName("species") 
    val species: String?,
    
    @SerializedName("dob") 
    val dob: String?,
    
    @SerializedName("tag_placement") 
    val tagPlacement: String = "",
    
    @SerializedName("visual_tag") 
    val visualTag: String?
)

/**
 * The root container for the linking payload.
 * This matches the "parents": [...] structure you requested.
 */
data class LinkingPayload(
    @SerializedName("parents") 
    val parents: List<ParentInfo>
)