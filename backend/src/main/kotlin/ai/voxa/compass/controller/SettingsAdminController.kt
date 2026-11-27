package ai.voxa.compass.controller

import ai.voxa.compass.service.DirectoryGroup
import ai.voxa.compass.service.GroupSummary
import ai.voxa.compass.service.ManagerAccessService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

data class ManagerGroupDto(val email: String, val name: String, val memberCount: Int)

data class EnableGroupRequest(val email: String)

data class ManagerPageDto(val items: List<Item>, val total: Int, val page: Int, val size: Int) {
    data class Item(val name: String, val email: String, val location: String?, val status: String)
}

@RestController
@RequestMapping("/api/admin/settings")
class SettingsAdminController(private val service: ManagerAccessService) {
    @GetMapping("/manager-groups")
    fun groups(@CompanyId companyId: String) = service.groups(companyId).map { it.toDto() }

    @PostMapping("/manager-groups")
    @ResponseStatus(HttpStatus.CREATED)
    fun enable(@CompanyId companyId: String, @RequestBody request: EnableGroupRequest) =
        service.enableGroup(companyId, request.email).toDto()

    @DeleteMapping("/manager-groups/{groupEmail}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disable(@CompanyId companyId: String, @PathVariable groupEmail: String) =
        service.disableGroup(companyId, groupEmail)

    @GetMapping("/available-groups")
    fun availableGroups(@CompanyId companyId: String, @RequestParam(required = false) q: String?): List<DirectoryGroup> =
        service.searchAvailableGroups(companyId, q)

    @GetMapping("/managers")
    fun managers(
        @CompanyId companyId: String,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): ManagerPageDto {
        val result = service.managers(companyId, page, size)
        return ManagerPageDto(
            items = result.items.map { ManagerPageDto.Item(it.name, it.email, it.homeLocation?.code, it.status.name) },
            total = result.total,
            page = result.page,
            size = result.size,
        )
    }

    private fun GroupSummary.toDto() = ManagerGroupDto(group.email, group.name, memberCount)
}
