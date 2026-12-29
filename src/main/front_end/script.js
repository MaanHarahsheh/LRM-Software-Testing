// Find the servlet link by the ID assigned in index.jsp.
const userLink = document.getElementById("user-link");
// Shared pages can load this script even if they have no servlet link.
if (userLink) {
    // The browser resolves href to the full URL. Setting title displays that URL on hover.
    userLink.title = userLink.href;
}

const faculty = document.getElementById("faculty");
const department = document.getElementById("department");
if (faculty && department) {
    function updateDepartments() {
        department.disabled = !faculty.value;
        for (const group of department.querySelectorAll("optgroup")) {
            group.hidden = group.dataset.faculty !== faculty.value;
            group.disabled = group.hidden;
            if (group.hidden && group.querySelector("option:checked")) {
                department.value = "";
            }
        }
    }
    faculty.addEventListener("change", updateDepartments);
    updateDepartments();
}
